# Rehearsing an in-place update without signing

From a trusted QA checkout with both commits available locally, pass full Git commit IDs in reviewed, proposed order. The example compares the inspector build with the earlier signing candidate.

```sh
python3 -B qa/check_v15_inputs.py f4d995feb38f2ac4c21a191c3178f381d5f8c065 22acb296025658261c223bed211642d673e98cb6
```

This example should exit 1 with **87 changed inputs**. Differences cover 54 main source and resource files, 23 app test files, the app Gradle file and nine scripts. Rerunning the old candidate checks out its old commit. It would omit the newer work.

- Exit 0 means the selected tracked inputs match by Git object ID and mode at each path. The command neither switches revisions nor runs their code.
- Exit 1 means review the differences. Exit 2 means the comparison could not be made. A shallow checkout must already contain both commits.
- The check includes the application, tests, scripts, Gradle files and wrapper, the release-test workflow and new root build inputs. It ignores QA tools, other workflows, docs, backend, repository metadata and site deployment configuration. Review these separately if relevant. Untracked files, runner state and resolved dependencies are outside this comparison.

The QA workflow checks its own commit against the pinned inspector revision. It passes a temporary Gradle override of 19, simulating installed codes of 18 and 15. The default app version stays unchanged. All four builds must be unsigned. Both release manifests are read by the phone helper's manifest checks using Android Build Tools, independently of the paired manifest checks. No phone, key, APK upload or release is needed.

This exercise does not establish the installed version, actual signing identity, device compatibility, or data preservation on upgrade. Use the [read-only phone checks](../docs/V15_SIGNING.md) before considering a signed build. Keep the installed app. Any signing or publishing still requires separate owner approval.
