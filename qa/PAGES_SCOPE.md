# Pages inventory check

30 December 2026 PKT. This isolated review starts at `gh-pages@3c90311` and extends the exclusion list from PR #3 (`af4d6be`) to cover the catalogue generator, QA folder and branch-only deployment guard. Keep the guard out of integration. No production settings changed.

I matched the ZIP digest of [Pages run 52614756148](https://github.com/AadilGillani/xyperota/actions/runs/52614756148) to the GitHub artifact record. The archive had 254 files, including Android and project files. I reviewed the inventory without opening signing material.

- `python3 -B qa/pages_scope.py pages.zip` checks the file list in an actual downloaded artifact. That run had 117 extra files relative to the site list.
- `python3 -B qa/pages_scope.py pages.zip --project-exclusions` models the exclusions on that old list. The result retains 137 site paths, including 102 HTML pages, the generated stylesheet, privacy page, both tracker feeds and the app catalogue. A separate local HTML check resolved 1,480/1,480 static same-host references against the projected paths, including directory index and clean HTML routes. It does not exercise HTTP, scripts, redirects or access controls.
- Synthetic checks accepted the exact path list and rejected a missing privacy page and added files from tools, QA or Android. Review changes to the baseline by hand. Do not replace it automatically from a new artifact.

No Jekyll build was run locally. The projection checks names only. Require an actual generated site check before publication. Tracker access policy and hosting changes require separate review.

## Check page destinations before deployment

31 December 2026 PKT. Run `python3 -B qa/pages_routes.py pages.zip` on a generated artifact or add `--project-exclusions` for a projection. Run `python3 -B -m unittest discover -s qa` for the synthetic controls. The inventory must match the reviewed paths before parsing. The tool reads only approved HTML and the phone, ROM and codename JSON files. It never executes scripts or follows a URL.

On the projection for the same run, 102 HTML pages contained 1,507 local references including same-page fragments and refresh targets. The paths resolve under the modeled routing rules. The fragment counts are 41 unique-on-page static destinations, 57 catalogue lookups, 40 decoder inputs and 93 ROM links. The decoder check covers the input pattern only.

Of the 93 ROM links, 85 have one or more release rows. Eight phone pages link to recognized device codes with no release rows in this snapshot. These are goya, miro, amethyst, emerald, zorn, degas, dada and rothko. The ROM page includes an explicit empty state. Preserve that message until matching releases and their sources are verified. Do not substitute another device's firmware.

This check cannot validate HTTP responses, dynamic interactions, firmware authenticity or deployment. Recheck the classifier if the site's routing code changes.

### Device history review

On `review/pages-device-history`, the eight phones above link to the catalogue by default. Each page reuses its existing feed request and offers device history when the exact codename has a release. Older bookmarks still show an explicit empty state and a way back. A device link requires an exact match. Typing in search returns to text matching.

I repeated the offline projection with the changed pages. Of 1,507 references on 102 pages, 85 still lead to device releases and eight now go to the full catalogue. The classifier reported no unresolved destinations. The original archive still contains 117 extra files. These checks do not establish what a new Pages build will include.

### Phone update estimates

On `review/pages-update-history` the 13 phones with mapped codenames use one shared script. The other nine pages state why no estimate is available and make no feed request for this card. An exact catalogue match can offer history even if its rows lack enough evidence for an estimate.

Count the first recorded UTC day of each distinct stable version. Multiple packages can describe one release. Use the latest consecutive series within a region, separating MIUI from HyperOS, major versions and build suffixes. At least three distinct dates are required. Conflicting series on the latest date, a sample feed or missing, future or invalid stable dates suppress forecasts. A past estimate becomes uncertain. A system release date cannot establish a patch date.

Run `node --test qa/rom-channel.test.cjs` and `node qa/phone-history-browser.cjs` for synthetic checks. The browser test uses the phone card, a local copy of the deferred script and mocked feed data at 360 and 1280 pixels. No website, firmware host or ad service is contacted.

The site inventory adds `phones/history.js`. Projecting the branch files over the reviewed archive gave 138 files and 1,520 resolved references across 102 HTML pages. Projecting the old archive alone will now report the new script missing. Require a freshly built archive to verify the generated site before deployment.

### Offline Pages build review

On `review/pages-offline-build`, use the Pages image digest from run 53029016596
with the network disabled. The root feed matches `gh-pages@4b986ac`.
The build stages 137 tracked site inputs, CNAME and the reviewed configuration.
For every other tracked path it creates an inert marker instead of copying project
content. The builder sees those paths, so failures to exclude them can be detected
without passing Android files or signing material to the container.

The check requires the exact 138 output paths including the generated stylesheet,
three byte-identical feeds and no unresolved static routes. It builds a temporary
archive in memory for the same route checker used on retained Pages artifacts.
No output is uploaded or deployed. Before integration, repeat the check on the
then-current feeds and inspect the actual hosting artifact separately.
