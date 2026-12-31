# Rehearsing an in-place update without signing

From a trusted QA checkout with both commits available locally, pass full Git commit IDs in reviewed, proposed order. The example compares the inspector build with the earlier signing candidate.

```sh
python3 -B qa/check_v15_inputs.py f4d995feb38f2ac4c21a191c3178f381d5f8c065 22acb296025658261c223bed211642d673e98cb6
```

This example should exit 1 with **87 changed inputs**. Differences cover 54 main source and resource files, 23 app test files, the app Gradle file and nine scripts. Rerunning the old candidate checks out its old commit. It would omit the newer work.

- Exit 0 means the selected tracked inputs match by Git object ID and mode at each path. The command neither switches revisions nor runs their code.
- Exit 1 means review the differences. Exit 2 means the comparison could not be made. A shallow checkout must already contain both commits.
- The check includes the application, tests, scripts, Gradle files and wrapper, the release-test workflow and new root build inputs. It ignores QA tools, other workflows, docs, backend, repository metadata and site deployment configuration. Review these separately if relevant. Untracked files, runner state and resolved dependencies are outside this comparison.

## Staged update review

The isolated branch `qa/v20-staged-updates` uses candidate `22acb29` as its sole parent. Its Android source and tests come from [fc61052](https://github.com/AadilGillani/xyperota/commit/fc61052f58598a9e8f4546904a4148fa105604b4). The two selected input changes relative to that reference are `scripts/v15_baseline.py` and `scripts/test_v15_phone.py`. The command above with the parent and this review revision should report 169 differences across 239 selected paths. QA, documentation and deployment exclusions are outside that comparison. No backend migrations or changes to the signing workflow are part of this branch.

The unsigned workflow checks the parent, Android tree and a pinned digest of the selected paths, modes and Git object IDs. It rehearses code 19 with synthetic installed codes 18 and 15. It checks the four unsigned builds and the compiled manifests independently of the simulated command-line tests.

Run `python3 -B qa/test_upgrade_cli.py` on POSIX for the offline phone simulations. These use disposable mock executables and synthetic files. They exercise both update orders, a changing split and different signer reports across Android API levels. No real phone or certificate is used.

This exercise does not establish the installed version, actual signing identity, device compatibility, or data preservation on upgrade. Use the [read-only phone checks](../docs/V15_SIGNING.md) before considering a signed build. Keep the installed app. Any signing or publishing still requires separate owner approval.
