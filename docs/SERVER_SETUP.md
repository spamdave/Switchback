# Server setup (Supabase)

The live project is already set up (schema, grants and anonymous sign-ins); its URL and publishable key
are in `gradle.properties`. These steps are for a new project.

Sharing, research and usage counts need a Supabase project. Until the app is built with one, online
features are off and nothing leaves the phone.

1. **Project.** In the Supabase dashboard, create a project (any name, e.g. `switchback`; free tier is fine).
2. **Schema.** Open *SQL Editor* and run each file in `supabase/migrations` in order (`0001_init.sql`, then
   `0002_grants.sql`).
3. **Anonymous sign-ins.** *Authentication → Sign In / Providers*: turn on **Allow anonymous sign-ins**.
   The app has no sign-in screen; each phone gets an anonymous account the first time it uploads.
4. **Connect the app.** *Project Settings → API*: copy the **Project URL** and the **anon public** key into
   `gradle.properties`:

   ```properties
   switchback.supabaseUrl=https://YOURPROJECT.supabase.co
   switchback.supabaseAnonKey=eyJ...
   ```

   The anon key is meant to ship inside apps: the row-level security rules in the schema decide what it
   can do. Never put the **service_role** key in the app.
5. Push; CI builds the APK with online features on.

See `docs/ADMIN.md` for reviewing research hikes and usage counts.
