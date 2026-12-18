# Remote build contract

The local project contains Kotlin source and the configuration that describes
the Android app. It does not contain the Android SDK, Gradle Wrapper, generated
build directories, or APKs.

The developer edits locally, commits and pushes to Git, then runs
`colab/MasterBuild.ipynb`. Colab checks out the app, creates its ignored Gradle
Wrapper, builds the APK, and presents the artifact for download. Wrapper and
build output changes remain in the Colab checkout and are never pushed back.
