# Build fix: InvalidFragmentVersionForActivityResult

CI reported `InvalidFragmentVersionForActivityResult` at `MainActivity.kt` because the resolved AndroidX Fragment dependency was older than 1.3.0 while the activity uses `registerForActivityResult`.

This patch explicitly adds `androidx.fragment:fragment-ktx:1.8.6` to `androidApp` through the version catalog. This satisfies the lint minimum and prevents an older transitive Fragment version from being selected.

No permission-request logic was changed. `MainActivity` continues using the Activity Result API.

Validation: source/configuration patch only. A full Gradle build and `lintVitalRelease` were not run in this environment; rerun the same CI workflow.
