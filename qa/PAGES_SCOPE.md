# Pages inventory check

30 December 2026 PKT. This isolated review starts at `gh-pages@3c90311` and extends the exclusion list from PR #3 (`af4d6be`) to cover the catalogue generator, QA folder and branch-only deployment guard. Keep the guard out of integration. No production settings changed.

I matched the ZIP digest of [Pages run 52614756148](https://github.com/AadilGillani/xyperota/actions/runs/52614756148) to the GitHub artifact record. The archive had 254 files, including Android and project files. I reviewed the inventory without opening signing material.

- `python3 -B qa/pages_scope.py pages.zip` checks the file list in an actual downloaded artifact. That run had 117 extra files relative to the site list.
- `python3 -B qa/pages_scope.py pages.zip --project-exclusions` models the exclusions on that old list. The result retains 137 site paths, including 102 HTML pages, the generated stylesheet, privacy page, both tracker feeds and the app catalogue. A separate local HTML check resolved 1,480/1,480 static same-host references against the projected paths, including directory index and clean HTML routes. It does not exercise HTTP, scripts, redirects or access controls.
- Synthetic checks accepted the exact path list and rejected a missing privacy page and added files from tools, QA or Android. Review changes to the baseline by hand. Do not replace it automatically from a new artifact.

No Jekyll build was run locally. The projection checks names only. Require an actual generated site check before publication. Tracker access policy and hosting changes require separate review.
