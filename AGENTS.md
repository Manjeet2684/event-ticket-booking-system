# Rules for the coding agent

`docs/ARCHITECTURE.md` is the design. Read it before working. If you disagree with it, say so and wait; do not silently deviate.

- Work sequentially through Phases 3–8. After a successful regression run, commit a local checkpoint and proceed automatically. Fix regressions before advancing. Stop for a genuine blocker requiring user intervention or after the final report. Keep Git operations local.
- TDD: write a test, run it, see it fail for the right reason, commit `test:`. Then the minimum code to pass, commit `feat:`. Then `refactor:` if useful.
- Never write implementation before its test. Never squash, amend dates or rewrite history.
- Small commits with messages that explain why.
- Every commit that used AI ends with two empty lines and then one `Co-authored-by: <Tool> <AI@users.noreply.github.com>` line for each tool that actually contributed to it (Codex, Claude, ChatGPT). Credit no tool that did not.
- Verify library versions and APIs against what is installed. Do not guess.
- No code copied from other repositories. No secrets in Git.
- Comments explain why, not what.
- Report real test results. If something fails, say so.
