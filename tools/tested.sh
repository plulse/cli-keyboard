#!/bin/bash
# Prints the commit whose pass on GitHub covers the code that is here, or nothing if there is none.
# Text, VERSION and BUILD don't count, so a pass still holds after a commit that only changed those.
# A pass on any branch of this repository counts, because the same commit holds the same code.
# Needs the full history, and GH_TOKEN with permission to read actions.
set -eu
C=$(git log -1 --format=%H -- . ':(exclude,glob)**/*.md' ':!VERSION' ':!BUILD')
for S in $(git rev-list --max-count=20 "$C..HEAD") $C; do
  N=$(gh api "repos/$GITHUB_REPOSITORY/actions/workflows/test.yml/runs?head_sha=$S&event=push&status=success" --jq .total_count)
  if [ "$N" -gt 0 ]; then echo "$S"; exit; fi
done
