# How CLI Keyboard and CLI GIFs talk

CLI Keyboard (`local.clikeyboard`) shows the GIFs in a folder. CLI GIFs (`local.cligifs`) searches for more on the internet. Each works without the other. Change this page first, then both apps.

## The keyboard asks

`online` on the keyboard's `gif` page opens CLI GIFs with `startActivityForResult`, from an invisible page of the keyboard's own (`Fetch.kt`):

- package `local.cligifs`, action `local.cligifs.FIND`, and nothing else: not what was typed, not which app it is for, and not the folder.

The button only shows if an app answers that action.

## CLI GIFs answers

- **A GIF was picked:** `setResult(RESULT_OK, intent)` and `finish()`. The intent's data is a `content://` address in CLI GIFs' own provider, with `FLAG_GRANT_READ_URI_PERMISSION`. The provider's name starts with `local.cligifs`. It is not exported, and has `grantUriPermissions`.
- **Nothing was picked:** `RESULT_CANCELED`.

The type is `image/gif`. A title may come along as `Intent.EXTRA_TITLE`, which the keyboard ignores for now.

The keyboard copies the file as soon as the page closes, so the address has to work for a minute after that. It must be a real GIF of at most 20 MB. Anything else is refused. GIF services don't allow their GIFs to be stored, so the copy is only for passing on: it is never listed or remembered, and it is deleted after ten minutes.

## The folder

The person chooses the folder once in each app that uses it, with Android's own folder picker. The keyboard only reads it. It shows files of type `image/gif` directly in the folder, not ones in folders inside it, and looks again each time its `gif` page opens.

An app that saves there names the file in plain words for what it shows, such as `happy cat.gif`, because the keyboard finds GIFs by file name.

## Why other apps can't use it

- The keyboard only takes a GIF as the answer to a page that it opened itself, after a tap on `online`. `Fetch` is not exported, and there is no receiver, service or link that another app could send a GIF to.
- The GIF goes by itself only into the box that was open when `online` was tapped, within a minute of being picked. In any other box the top line offers it for that minute, and only a tap puts it in. Some apps give all their boxes the same number, so there the keyboard can only tell that it is the same app.
- CLI GIFs has to be exported for this, so any app can open it. It should only return a GIF if `callingPackage` is `local.clikeyboard`, and otherwise act as if it was opened from its icon.
