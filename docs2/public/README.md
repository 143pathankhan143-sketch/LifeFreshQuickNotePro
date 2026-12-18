# Public policy pages (A5-01 / A5-03)

Self-contained static pages; no build step, no scripts, no external assets — safe to host on any static host (GitHub Pages works).

## Hosting (recommended: GitHub Pages from this repo)

1. Repo → Settings → Pages → Deploy from branch → select this branch/`main`, folder `/docs2/public` is NOT auto-servable from root Pages; instead choose one of:
   - Move these three files to a `docs/` folder or `gh-pages` branch root, or
   - Enable Pages on a dedicated public repo and copy `privacy.html`, `delete-account.html`, `index.html` there.
2. Verify the live URLs load without login, are not geofenced, and return HTTP 200 before submitting to Play Console.
3. Link the URLs in Play Console → App content → Privacy policy and Account deletion, and keep the in-app Last-Updated dates in sync (`legal_release_date` currently December 16, 2026).

## Owner checklist

- [ ] Publish and verify both URLs (no login, no geo blocks, HTTPS)
- [ ] Confirm application name and developer name match the Play listing exactly
- [ ] Confirm the deletion request process is operationally handled (email monitored, 30-day SLA real, identity verification real)
- [ ] Paste both URLs into Play Console forms (you submit, not the agent)
- [ ] Cross-check in-app policy text vs the public page after every policy change
