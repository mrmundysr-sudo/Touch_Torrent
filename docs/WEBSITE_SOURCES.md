# Website sources on the phone

Search → Add a source → Website source — on this phone.
Choose a JSON file using Android's document picker, or paste a direct HTTPS link to a definition.
Review the source name and search website, enter test words known to return results, tap Test search,
and review the sample titles. Save website source becomes available after a successful test.
The source is enabled immediately, persists across restarts and can be disabled or removed in Sources.
Nothing needs to run on a PC. Imports do not change the app's built-in source list.

RSS/Atom remains a separate option. Jackett/Prowlarr remains under Advanced connections.
Existing source IDs, enable preferences and API keys retain their previous format.

## Creating a definition

The adjacent `provider-examples/website-template.json` demonstrates the schema only; example.org
is not a search provider. A definition must be prepared against the actual HTML of each website.
Definitions from Jackett YAML, Prowlarr or other apps are not automatically compatible.

- `schemaVersion`: integer 1.
- `name`: display name, maximum 60 characters.
- `searchUrl`: HTTPS GET URL with `{q}` outside the host, replaced with URL-encoded search words.
- `results`: CSS selector matching each result row.
- `title`: selector within a row; its text becomes the title.
- `magnet`: optional selector within a row pointing directly to a magnet link.
- `torrent`: optional selector within a row pointing directly to a .torrent download link.
- `details`: optional selector within a row pointing to the details page.

At least one download selector is required. Links are read from href, relative links are resolved,
and only HTTPS download/detail URLs and BitTorrent magnet links are accepted. Titles, not HTML,
are rendered in the UI. Empty/mismatched pages produce an actionable error. Unknown fields and
invalid CSS selectors are rejected. Definitions are capped at 64 KB, HTML responses at 4 MB and
result parsing at 200 rows. The source test uses a 25-second timeout.

This first version reads static HTML with jsoup, not executable scripts. It does not run JavaScript,
solve browser challenges, log in, fetch detail pages, read JSON APIs, paginate, or extract size/seed
counts. Category filters are not applied by website definitions. A source needing those features
will require an expanded adapter. Source updates are manual: remove the old source and import/test
the replacement. A zero-match test cannot establish that selectors work, so cannot enable Save.
HTTPS redirects are checked on each hop. A definition's search host is visible before the first
search; do not import definitions from untrusted people.

## Version 2 — JSON APIs and deferred magnets

Version 1 definitions remain supported unchanged. Version 2 uses `schemaVersion: 2` and
`format: "html"` (default) or `"json"`. For JSON, `results` is `$` for a root array or a simple
dotted object path such as `data.items`. `title`, `magnet`, `torrent`, `details`, `infoHash`,
`sizeBytes`, `seeders`, `peers` and `uploadDate` are field paths relative to each object.
Numeric fields accept numeric strings; size is bytes, uploadDate is epoch seconds. A valid
40-character hex `infoHash` creates a BitTorrent magnet. `emptyResultTitle` optionally names
a provider's explicit no-results sentinel. Missing arrays/malformed mappings produce errors.

For HTML, `details` selects a link and `detailMagnet` selects the magnet link on that page.
This also works for JSON rows containing a `details` URL field. Only same-host HTTPS details
URLs are eligible for deferred lookup. Search does not fetch every detail page; Download or
Choose files retrieves the selected magnet. The source-import test verifies one deferred result
before Save becomes available.

Ready-to-import files: `provider-examples/torrentscsv.json`, `piratebay.json`, `linuxtracker.json`,
and `1337x.json`. These use the endpoints/selectors from the restored adapters, with distinct
imported display names to distinguish them from built-ins. 1337x may return HTTP 403.
No browser challenge or login support. These files do not add themselves automatically.

Version 2 supersedes the version 1 limitations above concerning JSON parsing and detail-page
lookup; pagination, automatic category mappings and HTML size/seed extraction remain unsupported.
