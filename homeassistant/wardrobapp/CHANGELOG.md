# Changelog

## 0.12.1

- A low rating now counts against the garment you didn't like, and not
  against everything worn with it, in outfit ideas and in **What could go**.
  Ratings you have already given are worked out again too.

## 0.12.0

- **Outfits for today** open the home screen. Say whether it's cold, mild or
  hot, and then whether it rains, and they change to suit: no more shorts with
  a winter coat. You say it by hand: the app does not read the weather from
  Home Assistant.
- **Swap one piece** of an outfit idea and keep the rest: the arrows under a
  garment trade it for the next best thing you own.
- **What could go**, in Statistics: the garments you might not miss, because
  the outfits they are in get low ratings, because hardly anything you own
  goes with them, or because you have another just like it. Each says why, and
  one tap archives it.
- Adding several garments opens the full garment form for each photo, one
  after another, instead of asking only for a category.
- South of the equator, outfit ideas follow your season: no more coats
  suggested in January in Buenos Aires or Sydney.
- "What you are missing" and "Things you may own twice" in Statistics no
  longer load forever on a wide window.
- **Undo** is easy to see on the line that offers it.

## 0.11.0

- **AI agents**: an agent on your home network, such as Claude Code, can use
  your wardrobe over MCP. It can search it, look at a garment's photo, get
  outfit suggestions, see what the wardrobe is missing, and save, rate or
  archive things, though never delete them. It has a port of its own, 8101,
  which stays closed until you give it a host port in this app's Network
  settings. The address, and a token for each wardrobe, are under
  **Settings → AI agents**.
- **Materials**: a garment can say what it is made of, such as cotton, wool or
  polyester, as many as it is, and the wardrobe can be filtered by them.
  Materials the app had already read from a photo or a shop's page show
  there too.
- **Search in plain words**, like "navy chinos for work", and the wardrobe
  turns it into filters.
- A new garment's type, pattern, fit and more are filled in from its photo.
  One imported from a shop link takes its type and material from the shop's
  description.
- **Archived** on the home screen now opens just your archived garments, and
  so does the archived count in Statistics. The wardrobe filter can show
  archived garments alongside the rest or on their own, and they are called
  "archived" everywhere.
- Cardigans are now under Mid-Layer. Any you had saved under Outerwear move
  there by themselves.
- Suggested outfits always come with shoes, add a jacket or coat outside
  summer, and include one accessory when you have one that suits. A
  suggested sweater or hoodie comes with a T-shirt or shirt to wear under it.
- A garment's line in the wardrobe list no longer shows seasons and style
  settings as raw English words.
- Adding a look no longer gets stuck on "Adding…".

## 0.10.0

- **Looks I like**, under the outfit ideas: save photos of outfits you like,
  from anywhere, and the suggestions lean towards outfits that look like
  them. Looks saved on a paired phone come here at its next sync, and the
  other way round.
- The app now reads a garment's style from its photo: how dressed-up,
  patterned, fitted and heavy it is. It does this only where you have not
  set it yourself in the garment's new Style section. The first start after
  updating reads every photo in the background, which takes a few minutes
  on a Raspberry Pi.
- Suggestions learn what you like from your ratings: how dressed-up,
  patterned or loud an outfit is, not just the exact garments in it.
  **Train your taste** rates ten outfit ideas in a row to teach it quickly.
- A photo with its background removed is shown whole, on a plain tile, and
  the garment is centred and fills it, on new cut-outs and the ones you
  already have.
- Deleting a garment or an outfit can be undone for a few seconds afterwards.

## 0.9.0

- Opened through Nabu Casa's remote address, **Settings** still shows a QR
  code for pairing a phone: it holds your Home Assistant's address on your
  home network, and the phone syncs when it is on your Wi-Fi. At home, the
  address in your browser is used as before.
- A garment synced from a phone with a web address in place of a photo no
  longer has the browser fetch that address; the garment shows with no
  photo instead.
- A phone sending a wrong or outdated pairing code, or anything else probing
  the sync port, costs the app much less: codes are checked from memory
  without opening every wardrobe, and refusals are logged once a minute with
  a count rather than once a request.

## 0.8.0

- Settings shows a QR code for pairing a phone, and says when the sync port
  still has to be opened. The app asks Home Assistant for access to the
  Supervisor API to find out which host port you gave it; that is all it does
  with it.
- A backup restored on a phone away from home no longer deletes, once the
  phone is back, what was added here in the meantime. What the backup lacks
  now counts as deleted from the moment of the restore, so anything added
  after it stays.
- A photo too large to cut out safely is refused with its size, instead of
  the server running out of memory.

## 0.7.0

- A layout for wide screens. On a computer, the app uses the whole window:
  a rail down the side instead of the bar along the bottom, and the wardrobe
  shows its filters, your clothes and the garment you pick side by side. Home,
  Outfits, Statistics, Settings and adding clothes are laid out for the room
  too. On a phone, or a narrow window, nothing changes.

## 0.6.0

- Remove a photo's background in the browser, from the garment form, from
  **Add several photos** and from a saved garment, as on the phone. The app
  does the work, so it takes a few seconds on a Raspberry Pi.

## 0.5.0

- A wardrobe can be deleted, under **Settings → Wardrobe → Delete**. Its
  clothes, outfits and photos are deleted from Home Assistant. A phone that
  synced with it keeps its own copy.

## 0.4.0

- Restoring a backup on a phone that syncs with this app now replaces the
  wardrobe here too, and on every other phone that syncs with it, instead of
  being undone by the next sync. Phones need this version to send a restored
  wardrobe.

## 0.3.0

- A wardrobe for each person. The first time you open the app it asks whose
  wardrobe this is: choose yours, or start a new one. After that it opens
  yours. Switch, rename or add wardrobes under **Settings → Wardrobe**.
- The wardrobe you already had is kept as it was, as **The original
  wardrobe**, and phones paired with it keep syncing with it.
- Each wardrobe has its own pairing code, so each person's phone syncs with
  their own wardrobe.
- After an update, the app shows what's new in it.

## 0.2.0

- The Android app can now sync with this one. Give the phone sync port a host
  port in the Network settings, and pair the phone with the code under
  **Settings → Phone sync**. Changes made on the phone and in the browser reach
  each other; when both changed the same thing, the latest change wins.
- **Make a new code** unpairs every phone at once.

## 0.1.0

- The first version: the whole wardrobe in Home Assistant's sidebar, with
  outfit suggestions, statistics and URL import, kept in Home Assistant's own
  storage and backups.
