# Workspace Agent Rules

- **Gradle builds & tests**: Always run via `powershell -File scripts/gradle-quiet.ps1 <tasks>` (never raw `gradlew.bat`).
- **Large specs**: Never read entire `PROJECT_SPEC.md` or `DESIGN_SYSTEM.md`. Use `grep`/`rg` or line-range reads for only the active phase.
- **Batch edits**: Edit all planned files first, then run compile + unit tests ONCE at the end.
