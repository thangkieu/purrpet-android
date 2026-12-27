# Purr Pet website

The homepage, privacy policy and terms of service, as plain files with no build step. A Cloudflare Worker serves what's in `public/`, the same way as Purrdo's site.

## Put it online

Once, in the Cloudflare dashboard:

1. Go to Workers & Pages, choose Create application, then GitHub, and pick `thangkieu/purrpet-android`.
2. Fill in:
   - Project name: `purrpet-site` (must match `name` in `wrangler.jsonc`)
   - Root directory: `website`
   - Build command: empty
   - Deploy command: `npx wrangler deploy`
3. Save and deploy. This also adds the address `purrpet.purrspective.uk`, which is set in `wrangler.jsonc`.

From then on every push to main puts the site online. Pushes that only change `website/` don't build the app.

To try it on a computer: `cd website && npm install && npm run dev`.

## Google Auth Platform, Branding

- App homepage: `https://purrpet.purrspective.uk`
- Privacy policy: `https://purrpet.purrspective.uk/privacy`
- Terms of service: `https://purrpet.purrspective.uk/terms`
- Authorised domain: `purrspective.uk`, verified in Google Search Console by an owner or editor of the Google Cloud project

## Keep it true

- `privacy.html` says exactly what the app saves and sends. Change it, and its date, before a version that does something else.
- Remove the line with the id `drive-soon` in `index.html` once a version with Google Drive is out.
- The pictures come from the app's `drawable-nodpi`. `*-moves.webp` has the six pictures of Feed, Play and Clean, a row for each.
