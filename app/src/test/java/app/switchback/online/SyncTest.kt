package app.switchback.online

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.switchback.Prefs
import app.switchback.data.HikeEntity
import app.switchback.data.SwitchbackDatabase
import app.switchback.data.TrackPointEntity
import app.switchback.data.TrailRepository
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Just enough of Supabase's auth and REST API, in memory, to check what the app sends. */
class FakeSupabase {
    val server = MockWebServer()
    val url: String get() = server.url("/").toString().trimEnd('/')
    val users = mutableListOf<String>()
    val shared = linkedMapOf<String, JSONObject>()
    val research = linkedMapOf<String, JSONObject>()
    val usage = mutableListOf<JSONObject>()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = synchronized(this@FakeSupabase) { handle(request) }
        }
        server.start()
    }

    private fun handle(r: RecordedRequest): MockResponse {
        val u = r.requestUrl!!
        val path = u.encodedPath
        val body = r.body.readUtf8()
        val user = r.getHeader("Authorization")?.removePrefix("Bearer ")?.takeIf { it in users }
        fun rows() = JSONArray(body).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        fun ok(json: String? = null) = if (json == null) MockResponse().setResponseCode(201) else MockResponse().setBody(json)
        return when {
            path == "/auth/v1/signup" -> {
                val id = UUID.randomUUID().toString()
                users += id
                ok(JSONObject().put("access_token", id).put("refresh_token", "r-$id").put("expires_in", 3600).put("user", JSONObject().put("id", id)).toString())
            }
            path == "/rest/v1/usage_daily" && r.method == "POST" -> {
                val new = rows()
                // Like the real server: write-only, so a repeat is a 409 conflict rather than a silent skip.
                if (new.any { n -> usage.any { it.getString("install_id") == n.getString("install_id") && it.getString("day") == n.getString("day") } }) {
                    MockResponse().setResponseCode(409).setBody("""{"code":"23505","message":"duplicate key"}""")
                } else { usage += new; ok() }
            }
            user == null -> MockResponse().setResponseCode(401).setBody("""{"message":"no account"}""")
            path == "/rest/v1/shared_hikes" && r.method == "POST" -> { rows().forEach { shared[it.getString("id")] = it.put("user_id", user) }; ok() }
            path == "/rest/v1/shared_hikes" && r.method == "DELETE" -> { shared.remove(u.queryParameter("id")!!.removePrefix("eq.")); ok() }
            path == "/rest/v1/research_hikes" && r.method == "POST" -> { rows().forEach { research["${it.getString("user_id")}/${it.getLong("local_id")}"] = it }; ok() }
            path == "/rest/v1/research_hikes" && r.method == "DELETE" -> {
                val id = u.queryParameter("user_id")!!.removePrefix("eq.")
                research.keys.removeAll { it.startsWith("$id/") }
                ok()
            }
            path == "/rest/v1/rpc/delete_my_account" -> {
                users -= user
                shared.values.removeAll { it.getString("user_id") == user }
                research.keys.removeAll { it.startsWith("$user/") }
                ok()
            }
            else -> MockResponse().setResponseCode(404)
        }
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SyncTest {
    private lateinit var fake: FakeSupabase
    private lateinit var db: SwitchbackDatabase
    private lateinit var prefs: Prefs
    private lateinit var api: Supabase
    private lateinit var usage: Usage
    private lateinit var sync: Sync
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() {
        listOf("switchback", "switchback-session", "switchback-usage").forEach {
            ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        fake = FakeSupabase()
        db = Room.inMemoryDatabaseBuilder(ctx, SwitchbackDatabase::class.java).allowMainThreadQueries().build()
        prefs = Prefs(ctx)
        api = Supabase(ctx, fake.url, "anon-key")
        usage = Usage(ctx) { prefs.usageStats }
        sync = Sync(db, api, prefs, usage)
    }

    @After fun tearDown() {
        fake.server.shutdown()
        db.close()
    }

    private suspend fun saveHike(name: String, shared: Boolean): Long = db.hikeDao().saveHike(
        HikeEntity(name = name, note = "note", startedAt = 1_700_000_000_000L, hasAltitude = true, distanceM = 1000.0, shared = shared),
        (0 until 5).map { TrackPointEntity(0, it, 27.0 + it * 1e-4, -82.5, it * 10.0, 1.0, false) },
        emptyList(), emptyList(),
    )

    @Test fun sharingNothingMakesNoAccountAndUploadsNoHikes() = runBlocking {
        saveHike("private", shared = false)
        sync.run()
        assertTrue(fake.users.isEmpty())
        assertTrue(fake.shared.isEmpty() && fake.research.isEmpty())
    }

    @Test fun shareThenUnshare() = runBlocking {
        val id = saveHike("ridge", shared = true)
        sync.run()
        assertEquals(1, fake.users.size)
        val row = fake.shared.values.single()
        assertEquals(5, row.getJSONArray("points").length())
        assertFalse("community rows carry no name", row.has("name"))
        assertTrue(db.hikeDao().hike(id)!!.shareSynced)

        db.hikeDao().setShared(id, false)
        sync.run()
        assertTrue(fake.shared.isEmpty())
        assertEquals("one account per phone", 1, fake.users.size)
    }

    @Test fun researchUploadsWhileOptedInAndIsDeletedAfterOptingOut() = runBlocking {
        saveHike("paddle", shared = false)
        prefs.research = true
        sync.run()
        assertEquals("paddle", fake.research.values.single().getString("name"))

        prefs.research = false
        sync.run()
        assertTrue(fake.research.isEmpty())
        assertFalse(db.hikeDao().hikes().single().researchSynced)
    }

    @Test fun deleteMyOnlineDataRemovesEverything() = runBlocking {
        val id = saveHike("ridge", shared = true)
        prefs.research = true
        prefs.sharing = "all"
        sync.run()
        assertEquals(1, fake.shared.size)
        assertEquals(1, fake.research.size)

        sync.deleteEverything()
        assertTrue(fake.shared.isEmpty() && fake.research.isEmpty() && fake.users.isEmpty())
        assertEquals("none", prefs.sharing)
        assertFalse(prefs.research)
        val h = db.hikeDao().hike(id)!!
        assertFalse(h.shared)
        assertEquals("ridge", h.name) // the hike itself stays on the phone

        sync.run()
        assertTrue("nothing comes back", fake.shared.isEmpty() && fake.users.isEmpty())
    }

    @Test fun usageCountsSendFinishedDaysOnly() = runBlocking {
        usage.count("hikes")
        val yesterday = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() - 86_400_000L))
        ctx.getSharedPreferences("switchback-usage", Context.MODE_PRIVATE).edit()
            .putString("days", JSONObject(ctx.getSharedPreferences("switchback-usage", Context.MODE_PRIVATE).getString("days", "{}")!!)
                .put(yesterday, JSONObject().put("hikes", 2).put("distance_m", 8000)).toString()).commit()
        sync.run()
        val row = fake.usage.single()
        assertEquals(yesterday, row.getString("day"))
        assertEquals(prefs.installId, row.getString("install_id"))
        assertTrue("no account for counts", fake.users.isEmpty())
        assertEquals(1, usage.finishedDays().size + 1) // today's count waits for tomorrow

        // A day sent before (say the app died before forgetting it) comes back as a 409 and counts as done.
        ctx.getSharedPreferences("switchback-usage", Context.MODE_PRIVATE).edit()
            .putString("days", JSONObject().put(yesterday, JSONObject().put("hikes", 2)).toString()).commit()
        sync.run()
        assertEquals(1, fake.usage.size)
        assertTrue(usage.finishedDays().isEmpty())

        prefs.usageStats = false
        usage.count("hikes")
        sync.run()
        assertEquals(1, fake.usage.size)
    }

    @Test fun communityTrailsJoinTheMapButNotYourTotals() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo = TrailRepository(db, prefs, scope)
            // Your hike runs 1 km east; someone else's runs 1 km north from its middle.
            val mPerLon = Math.cos(Math.toRadians(27.0)) * 111320
            db.hikeDao().saveHike(
                HikeEntity(name = "mine", note = "", startedAt = 1L, hasAltitude = false),
                (0..200).map { TrackPointEntity(0, it, 27.0, -82.5 + it * 5 / mPerLon, it * 4.0, null, false) },
                emptyList(), emptyList(),
            )
            val theirs = CommunityHike(
                "abc", 2L, false,
                (0..200).map { doubleArrayOf(27.0 + it * 5 / 110540.0, -82.5 + 500 / mPerLon, it * 4.0, 0.0, 0.0) },
                emptyList(), emptyList(),
            )
            repo.setCommunity(listOf(theirs))
            val s = withTimeout(10_000) { repo.state.first { st -> st.net.edges.any { !st.isMine(it) } } }
            assertTrue(s.net.totalLength > 1800)
            assertEquals(1000.0, s.ownLength, 30.0)
            assertTrue(s.net.nodes.any { s.net.degree(it) >= 3 })
        } finally {
            scope.cancel()
        }
    }

    @Test fun mapFilterPicksHikesOrPaddles() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo = TrailRepository(db, prefs, scope)
            val mPerLon = Math.cos(Math.toRadians(27.0)) * 111320
            suspend fun save(name: String, activity: String, lat: Double) = db.hikeDao().saveHike(
                HikeEntity(name = name, note = "", startedAt = 1L, hasAltitude = false, activity = activity),
                (0..200).map { TrackPointEntity(0, it, lat, -82.5 + it * 5 / mPerLon, it * 4.0, null, false) },
                emptyList(), emptyList(),
            )
            save("ridge", "hike", 27.0)
            save("bay", "paddle", 27.01)
            val all = withTimeout(10_000) { repo.state.first { it.hikes.size == 2 && it.net.edges.size == 2 } }
            assertEquals(2000.0, all.ownLength, 60.0)
            repo.setFilter("paddle")
            val paddles = withTimeout(10_000) { repo.state.first { it.net.edges.size == 1 } }
            assertTrue(paddles.net.edges.single().walked.single() == paddles.hikes.first { it.activity == "paddle" }.id.toString())
            assertEquals("all hikes still listed", 2, paddles.hikes.size)
            repo.setFilter("all")
        } finally {
            scope.cancel()
        }
    }
}
