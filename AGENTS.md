# Contribution guidelines

Follow the [architecture](docs/ARCHITECTURE.md) and [design decisions](docs/DECISIONS.md).
Discuss changes to the agreed design before implementation.

- For behavior changes, write and run a failing regression test first. Commit the test, the implementation that passes it and any subsequent refactoring as distinct steps.
- Keep commits small, explain their purpose and preserve the original history. Keep Git operations local.
- Verify dependency versions against the installed toolchain and report actual test results.
- Keep credentials and generated build output out of Git. Preserve original assessment conversations in `prompts/`.
- For each AI-assisted commit, leave two empty lines before the trailers. Use one `Co-authored-by: <Tool> <AI@users.noreply.github.com>` trailer per contributing tool.
