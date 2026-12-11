# HypnOS backup: one file for everything HypnOS keeps

A player's week of HypnOS (favourites, play times, their own shelves, hidden games, each shelf's sort, the options)
lives in the launcher's preferences, the card's `banana/playstats.tsv` and the Thor menu's own preferences. A
factory reset, a new card or a reflash loses the first and the last. The backup keeps them all in **one JSON file**,
`HypnOS-backup.json`, in the games folder (`roms/`; `Download/` when there is no games folder), made and restored from
the top screen's options (START, "Backup and restore": Back up now, Restore and add, Restore and replace). HypnOS
settings' Updates page has the same file's **Back up HypnOS** and **Restore HypnOS** (merge) rows ([settings.md](settings.md)).

**Nothing here has run on a Thor.** The format and its rules are checked on a PC (`tests/java/BackupTest`).

## The file

```json
{
  "format": "hypnos-backup",
  "version": 1,
  "made": "2026-12-10T18:04:00Z",
  "areas": {
    "home":     { "version": 1, "prefs": { ... }, "playstats": [ ... ], "collections": [ ... ] },
    "bottom":   { ... },
    "thormenu": { ... }
  }
}
```

| Key | What |
|---|---|
| `format` | always `hypnos-backup`; any other JSON is refused as "not a HypnOS backup" |
| `version` | the format's version, a whole number (1). A reader refuses a **newer** version calmly ("made by a newer HypnOS: update HypnOS to restore it") and changes nothing; it never half reads one |
| `made` | when it was made (UTC, ISO 8601), shown before a restore |
| `areas` | one object per area, by its name; each is read only by its own area. An area the reader doesn't know is kept in the file and skipped. Each area may carry its own `version` |

The file is written whole or not at all (a temporary beside it, synced, renamed over it: `BackupFormat.save`), indented
two spaces so a person can read and diff it, and is refused unread past 8 MB (a backup of settings is a few hundred kB
for 10000 games' play times).

### Preferences

An area's SharedPreferences go in as an object of their values with their types kept (`BackupFormat.prefs`,
`BackupPrefs` on Android), so a value comes back as the type its reader asks for (a wrong type is a ClassCastException
at the next start, launcher.md's Fail soft):

| Preference | In the file |
|---|---|
| String | `"text"` |
| boolean | `true` / `false` |
| string set | `["a", "b"]` (sorted) |
| int | `{"int": 3}` |
| long | `{"long": 1733850000000}` |
| float | `{"float": 1.25}` |

Anything else is skipped on restore (counted, logged).

### Restore: merge or replace

| | Merge (the default) | Replace |
|---|---|---|
| a preference the file names | the file's value | the file's value |
| a string set (favourites, hidden games) | joined: both kept | the file's |
| a preference the file doesn't name | kept | back to its default (removed) |
| play times (`playstats`) | per game, the larger of each count (a backup is an older copy: never added twice) | the file's, for every game it names; others kept as they are (the card's file is the Linux image's menu's too) |
| collections | by name: the games joined; a collection only in the file added (a new id if its id is taken here; its sort and filter, `shelf.collection:<id>`, moves with it) | the file's |

Keys that are only this boot's (the top screen's kept state, `topState.*`) and the device's own (`askedFiles`) are never
in the file.

## On the device

Home's options, Backup and restore (launcher.md, "sort and filter, collections, backup, resume"): Back up now writes the file to the games folder, else
Download, and says where; Restore and add (merge) or Restore and replace find the newest file of the two folders and ask
first, with its date. A file of a newer version, or one that isn't a HypnOS backup, is refused and nothing changes. In
safe mode only Home's own area is backed up, and restoring is off.

## Adding an area

### In the launcher's process (the bottom screen)

```java
BackupFormat.register(new BackupFormat.Area() {
    public String name() { return "bottom"; }
    public Map<String, Object> save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", 1L);
        m.put("prefs", BackupPrefs.save(prefs, k -> k.startsWith("bottom.")));
        return m;
    }
    public void restore(Map<String, Object> data, boolean replace) {
        Map<String, Object> p = BackupFormat.object(data.get("prefs"));
        if (p != null) BackupPrefs.restore(prefs, p, replace, k -> k.startsWith("bottom."));
    }
});
```

Register once (the Application or the activity's start; a second registration of the same name replaces the first).
`save` and `restore` run on the backup's worker thread, never the main thread; what they throw is logged and their
area left out (a backup) or skipped (a restore), the other areas go on.

### In another app (the Thor menu)

Copy `Json.java` and `BackupFormat.java` (plain Java) into the app's package and answer the launcher's calls on a
provider at `content://<package>.backup` (the Thor menu: `content://org.hypnos.thormenu.backup`), `call()` only,
exported and guarded by the launcher's signature permission `org.hypnos.permission.BACKUP` (the launcher declares
and holds it; both are signed with the platform key):

| call | arg / extras | returns |
|---|---|---|
| `backup` | none | a Bundle with `json`: the area's object as JSON text (`Json.write(map)`) |
| `restore` | extras `json` (the area's object as text) and `replace` (boolean) | an empty Bundle when done; null if it refused |

```xml
<provider android:name=".BackupBridge" android:authorities="org.hypnos.thormenu.backup"
    android:exported="true" android:permission="org.hypnos.permission.BACKUP" />
```

The launcher asks each such provider it knows (`Backup.BRIDGES`; the Thor menu's is there already) with a time limit;
an app that isn't installed, refuses, throws or is slow is left out and named in the log, the rest of the backup is
made. The area's name in the file is the provider's package's last part (`thormenu`).

The Thor menu's area is `android/thormenu` `ThorBackup` (thormenu.md, "Backup"). HypnOS settings (in the Thor menu,
on the bottom screen) also offers Back up and Restore; it asks the launcher's `HubBridge` with `call("backup")` and
`call("restore", "merge")` (or `"replace"`): the bridge runs the same backup or restore as Home's options and answers
once it is done, with a Bundle when it worked and null when it didn't (no file, safe mode, an area that didn't take
its part). One already on its way (Home's own) is waited for first: the call waits its turn on the main thread for up
to 20 s (and for the storage to be picked, in a process just started for it), then has 10 s of its 30 for its own
work, the Thor menu's provider 4 s of them (`Backup.BRIDGE_MS`). The Thor menu asks from its worker, never its main
thread. After a restore, from either side, `HomeActivity.restored` shows what changed: the library, the tabs, the
open sheet, screen care, the bottom screen.

Home's area (`Backup.HOME_KEYS`) and the bottom screen's (`Shade.backedUp`: `bottom.quiet`, `autostart`) never
keep one preference both: a restore would write it twice, and a replace of one area remove the other's
(`BackupTest` reads both rules from the sources).

## Code

| Class | What |
|---|---|
| `Json` | the little JSON reader and writer (plain Java) |
| `BackupFormat` | the document, its version check, the areas' registry, preferences as JSON, merge and replace, the file written whole (plain Java) |
| `BackupPrefs` | an area's SharedPreferences through BackupFormat (Android) |
