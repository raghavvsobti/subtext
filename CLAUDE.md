# Subtext: rules for changes

## Website download links

The website must always offer the newest app. `landing/download.js` is the only place that holds download addresses.

- Every download button has `data-download="<name>"`, with a matching entry in `landing/download.js`. Never write an address with a version or build number into a page.
- The page looks up the newest `v<name>-<code>` release on GitHub at each visit. A new build needs no website change. Until a release exists, or when GitHub does not answer, the button serves the copy in `landing/subtext.apk`.
- If you change a release tag, a file name or where a workflow publishes builds, change `landing/download.js` in the same commit.
- To pin a build or move to a store, set `url` for that entry.
- After a release, open the site and check that the button downloads the new build.
- When `versionName` changes, replace `landing/subtext.apk` with the signed build of that version too.
