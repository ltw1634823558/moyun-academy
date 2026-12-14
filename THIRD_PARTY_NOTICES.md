# Third-party notices

## Learning content and references

Knowledge points retain their `source_ref` URLs in `app/src/main/assets/content/`.
Those links are for attribution and further reading. They do not grant this
project rights to redistribute text, code, images, or trademarks from those
sites. Original summaries, exercises, explanations, and app code written for
this project are licensed under Apache-2.0. Upstream material keeps its own
license and terms.

Content references currently point to Wikipedia, MDN, arXiv, OWASP, the Python,
TypeScript, MySQL, Git, Docker, Spring, GitHub, JSON Schema, and Hugging Face
documentation, among other sources. The `source_ref` field on each knowledge
point is the authoritative per-item citation.

The files in `tools/fixtures/official_sample.*` are synthetic test fixtures and
do not reproduce official website content. Launcher artwork and screenshots are
original project materials.

## Software dependencies

The packaged application uses Kotlin and kotlinx libraries, AndroidX/Jetpack
Compose, Room, WorkManager, Dagger/Hilt, and Google Material Icons. Their
upstream project notices and license texts apply to the binaries shipped in the
APK. Test-only dependencies such as JUnit and Truth are not included in the APK.

The resolved release runtime graph, versions and Maven POM license declarations
are listed in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md). CI checks that
the inventory matches Gradle resolution. Transitive components keep their
upstream licenses. This project license does not relicense dependency code.

## Trademarks and product names

Android, Kotlin, Java, Python, Docker, GitHub, and other product names belong to
their respective owners. Their appearance in examples or documentation does
not imply endorsement.
