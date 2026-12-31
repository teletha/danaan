<p align="center">
    <a href="https://docs.oracle.com/en/java/javase/25/"><img src="https://img.shields.io/badge/Java-Release%2025-green"/></a>
    <span>&nbsp;</span>
    <a href="https://jitpack.io/#io.github.teletha/danaan"><img src="https://img.shields.io/jitpack/version/io.github.teletha/danaan?label=Repository&color=green"></a>
    <span>&nbsp;</span>
    <a href="https://teletha.github.io/danaan"><img src="https://img.shields.io/website.svg?down_color=red&down_message=CLOSE&label=Official%20Site&up_color=green&up_message=OPEN&url=https%3A%2F%2Fteletha.github.io%2Fdanaan"></a>
</p>

## Summary
**ToyBox** is a desktop *god application*: a fast, local-first suite that gathers the tools a power user would otherwise install one by one. It is written in Java so the same layout, shortcuts, themes, and behavior carry across platforms, and every activity shares one window, one action registry, and one visual language.

- **Launcher** — summon a keyboard-driven palette over any application with a global hotkey. It indexes installed programs, remembers what you launch, jumps to favorite folders by number, runs built-in commands (file manager, media library, console, display-mode toggle), and searches the web without leaving the keyboard.
- **File manager** — browse with pinned folder tabs instead of a directory tree, with clipboard and drag-and-drop, rename, batch delete backed by native Windows handling, ZIP compression, archive extraction, "open with" and run-as-administrator, hidden-file and size-unit preferences, and a terminal opened at the current folder.
- **Media library** — watch any number of folders and keep a SQLite catalog in sync incrementally, with live file-system events and a repair sweep. It reads EXIF, generates and caches thumbnails, derives smart tags from folder names, imports Picasa album keywords, and tracks tags, favorites, ratings, captions, near-duplicates, and perceptual similarity; images inside ZIP/7z archives are indexed in place.
- **Media viewer** — present images and video full screen with a video-site-style overlay, slideshow, zoom, libmpv playback (subtitles, chapters, speed, volume, resume), and a shortcut sheet generated from the live action registry. Navigation, selection, and playback stay on the keyboard.
- **Music player** — local audio rides the same libmpv core and viewer shell, so transport, volume, speed, and resume behave exactly as they do for video.
- **Git manager** — treat a workspace folder of repositories as one dashboard: status, ahead/behind counts, modified and untracked files, commit/push/pull, credentials, and a sync log. Background passes pull automatically, manual passes commit and push, and conflicts are resolved one file at a time.
- **Terminal multiplexer** — run multiple shell sessions in a vertical tab strip, rendered by libghostty-vt over pty4j with themes, backgrounds, fonts, selection, unread markers, and notifications. Console tabs remember the OpenCode session open in their directory, so a coding conversation can be restored with the tab.
- **Utility toy box** — a growing set of small tools: searchable settings with one-file backup and import, a theme picker, display-mode switching, a tag manager, archive browsing, an action/shortcut editor, a UI inspector, a live component showcase, and an update checker.

Everything is built on a reusable Swing component kit (laevatain), a shared action registry with rebindable shortcuts, FlatLaf themes with dark mode and live font scaling, English/Japanese localization, and a task system with progress, cancellation, and notifications. ToyBox runs on Java 25, keeps its catalog in a local SQLite file, and needs no cloud account.
<p align="right"><a href="#top">back to top</a></p>






## Prerequisites
ToyBox runs on all major operating systems and requires only [Java version 25](https://docs.oracle.com/en/java/javase/25/) or later to run.
To check, please run `java -version` on your terminal.
<p align="right"><a href="#top">back to top</a></p>

## Install
For any code snippet below, please substitute the version given with the version of ToyBox you wish to use.
#### [Maven](https://maven.apache.org/)
Add JitPack repository at the end of repositories element in your build.xml:
```xml
<repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
</repository>
```
Add it into in the dependencies element like so:
```xml
<dependency>
    <groupId>io.github.teletha</groupId>
    <artifactId>danaan</artifactId>
    <version>1.0</version>
</dependency>
```
#### [Gradle](https://gradle.org/)
Add JitPack repository at the end of repositories in your build.gradle:
```gradle
repositories {
    maven { url "https://jitpack.io" }
}
```
Add it into the dependencies section like so:
```gradle
dependencies {
    implementation 'io.github.teletha:danaan:1.0'
}
```
#### [SBT](https://www.scala-sbt.org/)
Add JitPack repository at the end of resolvers in your build.sbt:
```scala
resolvers += "jitpack" at "https://jitpack.io"
```
Add it into the libraryDependencies section like so:
```scala
libraryDependencies += "io.github.teletha" % "danaan" % "1.0"
```
#### [Leiningen](https://leiningen.org/)
Add JitPack repository at the end of repositories in your project().clj:
```clj
:repositories [["jitpack" "https://jitpack.io"]]
```
Add it into the dependencies section like so:
```clj
:dependencies [[io.github.teletha/danaan "1.0"]]
```
#### [Bee](https://teletha.github.io/bee)
Add it into your project definition class like so:
```java
require("io.github.teletha", "danaan", "1.0");
```
<p align="right"><a href="#top">back to top</a></p>


## Google Drive settings sync

In an official release, open **Settings → Settings sync → Sign in with Google** on each device and use the same Google account. ToyBox syncs appearance, language, file-list preferences, console text size and background layout, notifications, and application shortcuts. Shortcut assignments sync as one profile and keep their original modifier keys. Windows devices also share the launcher hotkey and can override it locally in the Launcher settings.

Enable **Sync console background images** on each device that should share the actual pictures. ToyBox uploads a copy of the selected image (up to 3840 pixels per side and 8 MiB) into the app's private Drive folder. Original image files and local paths are not changed or uploaded as settings. If the new picture cannot be downloaded, the current background stays in use. Conflicting values appear under **Review conflicts**. Settings still work offline, and console tab paths, SQLite, and caches stay local. The local refresh token is stored in an owner-only file under `~/.toybox/google-settings/`, outside ToyBox settings exports.

**Release setup (maintainers only):** Enable the Drive API and register an [OAuth desktop client](https://developers.google.com/identity/protocols/oauth2/native-app) and consent screen for `https://www.googleapis.com/auth/drive.appdata` in ToyBox's Google Cloud project. For public distribution, set the consent screen to **In production**. Put `clientId` and, if required by the desktop client, `clientSecret` in `src/main/resources/toybox-google-oauth.properties`. This also configures local and JitPack builds when the file is included in their source. The desktop OAuth values are bundled in the public JAR, so never supply a web client secret, service account key, or user token. Users need only their Google account; there is no ToyBox server to run.

The release workflow accepts the bundled file without extra GitHub configuration. To override it for a release, set the GitHub Actions repository variable `TOYBOX_GOOGLE_CLIENT_ID` and, if needed, the repository secret `TOYBOX_GOOGLE_CLIENT_SECRET`. These names can also be used as environment variables when starting ToyBox for local testing.

## Contributing
Contributions are what make the open source community such an amazing place to learn, inspire, and create. Any contributions you make are **greatly appreciated**.
If you have a suggestion that would make this better, please fork the repo and create a pull request. You can also simply open an issue with the tag "enhancement".
Don't forget to give the project a star! Thanks again!

1. Fork the Project
2. Create your Feature Branch (`git checkout -b feature/AmazingFeature`)
3. Commit your Changes (`git commit -m 'Add some AmazingFeature'`)
4. Push to the Branch (`git push origin feature/AmazingFeature`)
5. Open a Pull Request

The overwhelming majority of changes to this project don't add new features at all. Optimizations, tests, documentation, refactorings -- these are all part of making this product meet the highest standards of code quality and usability.
Contributing improvements in these areas is much easier, and much less of a hassle, than contributing code for new features.

### Bug Reports
If you come across a bug, please file a bug report. Warning us of a bug is possibly the most valuable contribution you can make to ToyBox.
If you encounter a bug that hasn't already been filed, [please file a report](https://github.com/teletha/danaan/issues/new) with an [SSCCE](http://sscce.org/) demonstrating the bug.
If you think something might be a bug, but you're not sure, ask on StackOverflow or on [danaan-discuss](https://github.com/teletha/danaan/discussions).
<p align="right"><a href="#top">back to top</a></p>


## Dependency
ToyBox depends on the following products on runtime.
* [JavaEWAH-1.2.3](https://mvnrepository.com/artifact/com.googlecode.javaewah/JavaEWAH/1.2.3)
* [annotations-26.1.0](https://mvnrepository.com/artifact/org.jetbrains/annotations/26.1.0)
* [commons-codec-1.23.0](https://mvnrepository.com/artifact/commons-codec/commons-codec/1.23.0)
* [conjure-1.2.2](https://mvnrepository.com/artifact/io.github.teletha/conjure/1.2.2)
* [flatlaf-3.8](https://mvnrepository.com/artifact/com.formdev/flatlaf/3.8)
* [flatlaf-extras-3.8](https://mvnrepository.com/artifact/com.formdev/flatlaf-extras/3.8)
* [flatlaf-intellij-themes-3.8](https://mvnrepository.com/artifact/com.formdev/flatlaf-intellij-themes/3.8)
* [imagify-1.3.1](https://mvnrepository.com/artifact/io.github.teletha/imagify/1.3.1)
* [jna-5.19.1](https://mvnrepository.com/artifact/net.java.dev.jna/jna/5.19.1)
* [jna-platform-5.19.1](https://mvnrepository.com/artifact/net.java.dev.jna/jna-platform/5.19.1)
* [jsvg-2.2.0](https://mvnrepository.com/artifact/com.github.weisj/jsvg/2.2.0)
* [kotlin-stdlib-2.4.20](https://mvnrepository.com/artifact/org.jetbrains.kotlin/kotlin-stdlib/2.4.20)
* [laevatain-1.0](https://mvnrepository.com/artifact/io.github.teletha/laevatain/1.0)
* [miglayout-core-11.5.2](https://mvnrepository.com/artifact/com.miglayout/miglayout-core/11.5.2)
* [miglayout-swing-11.5.2](https://mvnrepository.com/artifact/com.miglayout/miglayout-swing/11.5.2)
* [org.eclipse.jgit-8.0.0.202612020050-r](https://mvnrepository.com/artifact/org.eclipse.jgit/org.eclipse.jgit/8.0.0.202612020050-r)
* [psychopath-2.4.2](https://mvnrepository.com/artifact/io.github.teletha/psychopath/2.4.2)
* [pty4j-0.14.0](https://mvnrepository.com/artifact/org.jetbrains.pty4j/pty4j/0.14.0)
* [sevenzipjbinding-26.06-2.3](https://mvnrepository.com/artifact/net.sf.sevenzipjbinding/sevenzipjbinding/26.06-2.3)
* [sinobu-4.16.0](https://mvnrepository.com/artifact/io.github.teletha/sinobu/4.16.0)
* [slf4j-api-2.1.0-alpha1](https://mvnrepository.com/artifact/org.slf4j/slf4j-api/2.1.0-alpha1)
* [sqlite-jdbc-3.55.0.0](https://mvnrepository.com/artifact/org.xerial/sqlite-jdbc/3.55.0.0)
* [xz-1.12](https://mvnrepository.com/artifact/org.tukaani/xz/1.12)
<p align="right"><a href="#top">back to top</a></p>


## License
Copyright (C) 2026 The DANAAN Development Team

MIT License

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
<p align="right"><a href="#top">back to top</a></p>
