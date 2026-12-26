#!/bin/bash
# Prints a commit that has the same code as here and passed the tests on GitHub, or nothing if there is none.
# The code itself is compared, so the branch and how a commit got here don't matter. Text, VERSION and BUILD
# don't count. It looks at the last 100 passes, and older code is simply tested again.
# Needs the full history, and GH_TOKEN with permission to read actions.
set -eu
PASSED=$(gh api "repos/$GITHUB_REPOSITORY/actions/workflows/test.yml/runs?event=push&status=success&per_page=100" --jq '.workflow_runs[].head_sha')
for C in $PASSED; do
  git cat-file -e "$C^{commit}" 2>/dev/null || continue
  if git diff --quiet "$C" HEAD -- ':/' ':(top,exclude,glob)**/*.md' ':(top,exclude)VERSION' ':(top,exclude)BUILD'; then echo "$C"; exit; fi
done
