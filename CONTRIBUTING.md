# Contributing to RasadStock

## Before you start

Search existing issues for the workflow you want to improve. Describe the affected role, platform and expected result using fictional examples. For vulnerabilities, follow the [security policy](SECURITY.md).

## Make a focused change

1. Follow the [local setup](README.md#setup) and create a branch for one issue.
2. Reproduce the problem with fixtures or an isolated development account. For conversion bugs, include the entered quantity, unit multiplier and expected base quantity.
3. Keep shared rules in `shared/` and platform-specific integrations in the relevant source set. Preserve the append-only dispatch and stock movement history.
4. Add coverage for the expected result, invalid input and a failure such as a connection loss during submission. Check that retries cannot duplicate a movement.

## Verify and submit

Run the [verification commands](README.md#verification) and build the Android debug app. For UI changes, check Persian right-to-left layout on a phone and a wide browser. Test Persian and Arabic digits in changed quantity fields.

Review `git diff --cached --check` and the staged diff. In the pull request, link the issue, summarize the effect on each role and record which checks passed or remain outstanding. Use only synthetic data in screenshots, exports and logs.
