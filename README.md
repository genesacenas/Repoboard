# RepoBoard

GitHub management from the phone — simple, effective.

GitHub's website is a wrapper over GitHub's API, and the wrapper
is not designed for a phone. RepoBoard skips the wrapper: it
speaks to the API directly with the user's own personal access
token, and the whole work of managing a repository stands on one
direct face.

## What it does

- **Door 1 — Read.** Your repositories in one list, narrowed as
  you type. Each repo opens to its facts, its files (folders walk
  down, Back walks up), its last 30 commits, its branches, and
  its issues. Text files are read on the face; binary files are
  named for what they are.
- **Door 2 — Write.** Edit a text file and commit it back, or
  create a new file in the folder you are browsing. Every write
  passes a confirm dialog first, and updates carry the file's
  blob sha — a file changed elsewhere refuses instead of being
  silently overwritten.
- **Door 3 — Bytes in and out.** Download any file to the phone's
  Downloads. Import a file from the phone into a repo as a commit
  (binary and all, creating or replacing). Export a whole repo
  as a .zip into Downloads.
- **Door 4 — New repository.** Create a repo from the desk:
  name, description, and the private switch. The newborn arrives
  with a README and a main branch, ready for every door. This
  repository itself was created by RepoBoard through this door.

- **Render.** A Markdown file can be shown rendered. RepoBoard asks
  GitHub itself for the HTML, so the page matches github.com
  (task lists, alerts, emoji, code highlighting); relative images
  and links are resolved, and private-repo images load with your
  token. Besides Markdown it renders reStructuredText, AsciiDoc,
  Org, Textile, Creole, MediaWiki, POD and RDoc through GitHub, and
  shows `.html` pages as written (script off). The rendered page
  follows the phone's light or dark setting. If GitHub can't be
  reached, a local CommonMark renderer takes over for Markdown.
- **Install builds.** Download the newest Actions artifact or
  release APK of a repo and hand it to the system installer.
- **Share APK link.** Sends a link, never the file: Messenger and
  Gmail refuse APK attachments. The shelf lists the repo's published
  releases that carry an APK; pick one, then send the download link,
  the release page, or both, or copy the link. Build artifacts cannot
  be shared this way (GitHub asks every downloader to sign in), and a
  private repo's link opens only for people with access to it. The message carries the APK's
  SHA-256, so the receiver can check the file matches. Or show a QR code of the download link or the release page, for
  someone next to you: their camera reads it and opens the link. The QR can be saved as an image in
  Pictures/RepoBoard, or shared as a picture.

## The token

Yours, and only yours. A fine-grained personal access token,
kept in app-private storage on the phone and spoken only to
api.github.com. Permissions are raised one at a time, only when
a door names its need:

- Metadata — read (the baseline)
- Contents — read and write (Door 2 and Door 3)
- Issues — read (the Issues door)
- Administration — read and write (Door 4, creating repos)

## Facts

- Package `com.bainamigo.repoboard`, version 1.9.4 (the version
  lives in `AndroidManifest.xml`; the build script reads it)
- Pure Android framework, Java; the only libraries are the
  commonmark jars in `libs/` (local Markdown fallback)
- Built by hand on the command line (aapt2, javac, d8,
  zipalign, apksigner) — no IDE, no Gradle
- minSdk 29, targetSdk 34, about 0.2 MB with the commonmark jars
- Permissions: INTERNET, ACCESS_NETWORK_STATE and
  REQUEST_INSTALL_PACKAGES (installing APKs you download from
  your own repos), nothing else
- Status: in evaluation on the builder's phone, where it
  replaced the official GitHub app on 2026-11-27

Developed by Bain Amigo
