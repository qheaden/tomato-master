# Optional Todoist integration

- Configure a public client in Vite. Use authorization code with S256 PKCE, one-time state and rotating session credentials.
- Bind the main task list to the authenticated user. Keep Side Quests and preexisting local tasks independent.
- Persist command UUIDs with linked tasks. Send item_add before item_close, reusing UUIDs for retries. Reconcile by remote ID only after fetching every active page.
- Refresh after changes, on reconnect, on focus and every visible minute. Keep selection and ordering local.
- Test OAuth, offline retries, recurring tasks, pagination, account isolation and the browser workflow with mocked requests. See README for live testing.
