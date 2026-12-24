# Mihon Upscale Panel

English | [简体中文](README.zh-CN.md)

A personal fork of [Mihon Upscale](https://github.com/HaoweiLi97/mihon_img_upscale), a [Mihon](https://github.com/mihonapp/mihon) fork with AI image enhancement. It is made for reading manga on a small phone screen and adds three things on top of Mihon Upscale:

- **Panel-by-panel reading**: a page is cut into its panels and you read them one by one, zoomed in.
- **Cloud backup and automatic sync**: the backup file is kept on WebDAV or OneDrive, and the library and the reading progress move between devices by themselves.
- **Missing extensions by name**: after a restore the app says which extensions are missing and offers to install them, instead of showing source ids.

Everything Mihon Upscale has is kept: AI image enhancement on the GPU or NPU, book page turns, ink filters, chapter sync to WebDAV or OneDrive, and browsing local and remote files. The [upstream README](https://github.com/HaoweiLi97/mihon_img_upscale) describes those.

The app installs as **Mihon Upscale Panel** (`app.mihon.upscale.panel`), beside Mihon and Mihon Upscale, and needs Android 8.0 or newer. Prebuilt APKs are on the [Releases](https://github.com/awerdswww/mihon-upscale-panel/releases) page (`arm64-v8a` for most phones, `universal` for other devices), or build it yourself.

## Panel-by-panel reading

The settings are in the reader's settings sheet, **Reading mode** tab, and in **Settings → Reader**.

| Setting | What it does |
| :--- | :--- |
| Panel-by-panel navigation | Zoom into each detected panel before turning the page |
| Hide around the current panel | Fill everything outside the zoomed panel with the reader background |
| Panel reading direction | Left to right, right to left, or the same as the page turns; it doesn't have to follow the reading mode |
| 4-koma pages | Read pages of stacked cells down one column, then the next; on a page with an illustration over cells of a size, read the illustration, the right column, then the left one; with the illustration under them, the columns first and the illustration last. Other pages are left as they are |
| Step through wide strips in slices | Panels too wide or tall to be enlarged are shown in two or more parts |

A small label shows how many panels the page has and which one you are on. Narrow columns beside 4-koma cells, usually the author's notes, are read after the cells. On a page printed as a grid of equal cells, a cell that a speech bubble or an effect blurred with its neighbour is put back on the grid, so that it is zoomed as one cell, and a cell that was joined to the picture under it is cut off at its frame line. A gutter that ends on the edge of the image, as on pages cropped to their frame lines, is found too. Panels are detected on each page and followed when borders are cropped or when the enhanced image replaces the original.

Panel-by-panel reading exists in the classic paged viewers only. Leave **Use high quality renderer** off: that viewer has no panel navigation.

## Cloud backup and automatic sync

**Settings → Data and storage → Cloud backup** keeps the app's backup files (`.tachibk`) in a folder of the WebDAV or OneDrive connection saved under **Settings → Remote sync**. Only backup files go there, never manga. The page lists the backups, restores or deletes one, uploads one right away, and shows when the last upload was. The newest ten backups made by this app are kept.

This is separate from the chapter sync that Mihon Upscale already has under **Remote sync**; that one stores chapter files, and only for the categories you pick.

**Automatic sync**, off by default, keeps the library and the reading progress of the devices that use the same cloud folder alike:

- A backup is uploaded when you leave the reader (back, home, another app or the screen turning off), and about 45 seconds after a change to the library.
- When the app is opened or comes back to the foreground, and then every two minutes while it stays open, backups that other devices uploaded are merged.
- Merging never moves progress back: read chapters stay read and the further page wins, so devices that were apart for a while catch up in any order.
- Only library entries, categories and progress are merged. The settings stay each device's own, and removing a title or marking a chapter as unread on one device doesn't reach the others.

On a new device, restore the newest backup once by hand from the same list, with the settings and the extension repos ticked. From then on the automatic sync takes over.

This was tested with WebDAV only. The OneDrive path is written but has not been tried with an account.

## Missing extensions

A backup keeps the name and the language of each of its sources. **Settings → Data and storage → Missing extensions**, the button on the restore notification and the warning on a manga whose source isn't installed all open a list of what the library needs and doesn't have, grouped by extension, with an install button for each or for all. Where the manga screen used to show a source id, it now shows the source's name.

Backups written by this fork carry one more field per source, its language. Other Mihon versions ignore it and read the files as before; their backups are read as before too.

## Building

You need JDK 17 or newer, the Android SDK (its path goes into `local.properties`), and the NDK and CMake versions Gradle asks for.

```sh
./gradlew assembleRelease
```

The APKs land in `app/build/outputs/apk/release/`; `app-arm64-v8a-release.apk` is the one for most phones. A release build is signed with the key described in `keystore.properties` in the repository root (copy `keystore.properties.example` to start one); without that file it is signed with the debug key. Builds signed with different keys don't update each other, so keep the key you install with; a build you make yourself doesn't update a released APK, which is signed with the key of the releases. Add `-Pinclude-telemetry=false` to leave telemetry out. The NPU backends need extra model preparation; see the upstream README.

## License and models

The code is under the [Apache License 2.0](LICENSE), like Mihon, with the upstream copyright notices kept:

```text
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project
```

The image enhancement models come with their authors' licenses:

| Models | License |
| :--- | :--- |
| AnimeJaNai v2 UltraCompact, sudo UltraCompact | CC BY-NC-SA 4.0, non-commercial only; see the `ATTRIBUTION.txt` next to the files |
| SPAN NomosUni Photo | CC BY 4.0; see the `ATTRIBUTION.txt` next to the files |
| Real-ESRGAN | BSD-3-Clause, [xinntao/Real-ESRGAN](https://github.com/xinntao/Real-ESRGAN) |
| Anime4K | MIT, [bloc97/Anime4K](https://github.com/bloc97/Anime4K) |
| Real-CUGAN, Waifu2x, W2xEX | See their project pages: [Bilibili AI Lab](https://github.com/bilibili/ailab/tree/main/Real-CUGAN), [nagadomi/waifu2x](https://github.com/nagadomi/waifu2x), [W2xEX models](https://huggingface.co/randomblock1/W2xEX-ESRGAN). Not all of them state a license for the models. |

This is a personal, non-commercial build. Check a model's terms before using it for anything else.

The project hosts no manga content and is not affiliated with third-party content providers.
