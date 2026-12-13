# Mock Walker

**English** | [繁體中文](README_zhtw.md)

An Android app that fakes GPS by "walking" on an OpenStreetMap map (osmdroid). It can walk circles, follow
routes you draw, sweep every part of an area, and turn text or shapes into routes. Other apps on the
phone see the position, speed and heading change as it walks.

- Android 8.0 or newer

---

## Contents
1. [One-time setup](#one-time-setup)
2. [The screen](#the-screen)
3. [Circle mode: walk in circles](#circle-mode-walk-in-circles)
4. [Route mode: follow a route](#route-mode-follow-a-route)
5. [Landmark mode: landmarks and favorites](#landmark-mode-landmarks-and-favorites)
6. [Speed, random speed and GPS drift](#speed-random-speed-and-gps-drift)
7. [Profiles, export and import](#profiles-export-and-import)
8. [Search, locate and map types](#search-locate-and-map-types)
9. [Editing while walking](#editing-while-walking)
10. [Notification and background running](#notification-and-background-running)
11. [Data storage](#data-storage)
12. [FAQ](#faq)
13. [Development: build and checks](#development-build-and-checks)
14. [How it works](#how-it-works)

---

## One-time setup
1. **Enable Developer options**: Settings › About phone › tap Build number 7 times.
2. **Pick the mock location app**: Settings › System › Developer options › Select mock location app › **Mock Walker**.
3. **Open the app and grant permissions**: location (precise) and notifications. Walking works without the
   notification permission, but you won't see its status or the Stop button in the notification shade.

If you tap Start before step 2, the app shows "Mock location unavailable"; its **Developer options** button
opens the settings page.

---

## The screen

```
┌──────────────────────────────────────┐
│ ┌──────────────────────────────┐     │
│ │ Search place or lat,lon    🔍│     │  ① Search bar
│ └──────────────────────────────┘     │
│                                 (◎)  │  ② Go to the phone's GPS position
│                                 (▦)  │  ③ Map type: Map / Satellite / Hybrid
│                                 (⚙)  │  ⑩ Tools: speed, profiles, export, import…
│              M  A  P                 │  ④ Map: a tap adds a point, sets the center
│        ● 1 ── ● 2 ── ● 3             │     or adds a landmark, depending on the mode
│                   ▲ (walker arrow)   │     blue = being edited, red = being walked
│      ★ Landmark name                 │
│                                      │
│ ┌──────────────────────────────────┐ │
│ │ Route: 3 waypoints   [Start]  ▾  │ │  ⑤ Header: status, Start/Stop, collapse
│ │ [ Circle | Route | Landmark ]    │ │  ⑥ Mode
│ │ [Once|Back & forth|Loop|Random]  │ │  ⑦ Controls for the mode (Route shown)
│ │ Undo  Clear  [Save] [Routes]     │ │
│ │ [Shapes] Move  Cut  Paste Rotate │ │
│ │ Speed 15.0 km/h · drift ›        │ │  ⑧ Speed (tap to change)
│ │ Length 320 m, one pass 1 min 17 s│ │  ⑨ Status
│ └──────────────────────────────────┘ │
└──────────────────────────────────────┘
```

| # | Control | What it does |
|---|---------|--------------|
| ① | Search bar | Type a place name (looked up with OpenStreetMap Nominatim) or coordinates such as `25.0330,121.5654`. The map moves there and the current mode acts on it, see [Search](#search). |
| ② | Locate | Moves the map to the phone's current GPS position and puts a blue dot there. |
| ③ | Map type | Switches between Map (OpenStreetMap), Satellite (Esri imagery) and Hybrid (imagery with roads and place names). The choice is remembered. |
| ④ | Map | Pinch to zoom, drag to pan. What a tap does depends on the mode. Shapes being edited are blue, the walk in progress is red, and the red arrow shows the current position and heading. |
| ⑤ | Header | On the left, the center coordinates, waypoint count or landmark count. **Start / Stop** starts or stops the walk. **▾ / ▴** collapses or expands the panel; Start/Stop stays reachable when it is collapsed, and the map gets more room. |
| ⑥ | Mode | **Circle**, **Route** or **Landmark**. |
| ⑦ | Mode controls | Change with the mode, see the sections below. |
| ⑧ | Speed | The walking speed, `±5` when random speed is on, the live speed while walking, and `drift` when GPS drift is on. Tap it to open the [speed dialog](#speed-random-speed-and-gps-drift). |
| ⑨ | Status | What is being walked, plus the length or area of the shape being edited, how long one pass takes, and what to do next. |
| ⑩ | Tools | A menu: **Speed…**, **Profiles…**, **Export routes & landmarks…**, **Import routes & landmarks…** and **GPS update interval…**, see [Profiles, export and import](#profiles-export-and-import). |

### Map markers
| Marker | Meaning |
|--------|---------|
| Green dot `1` | Route start |
| Orange dots `2`, `3`… | The other waypoints, numbered in order |
| Blue line / circle | Route or circle being drawn, not saved yet |
| Orange line / circle | Saved route or place that is selected: edits save to it and Start walks it |
| Teal line / circle | Other saved routes and places; tap to select |
| Red line / circle | Route or circle being walked |
| Red dot with a white arrow | Current mocked position, pointing the way it walks |
| Blue dot | Phone GPS position from the locate button |
| Purple ★ with a name | Landmark |
| Colored symbol with a name (larger) | Favorite landmark; symbol and color follow its category |

---

## Circle mode: walk in circles
Walks around a circle again and again.

1. Tap **Circle**.
2. Set the center: tap the map, search a place, type coordinates, or tap a landmark and pick
   **Set as center**. A blue circle appears.
3. Set the radius with the **Radius** slider, 1 m to 1 km. The status shows the circumference and
   how long one lap takes.
4. Tap **Start**. The circle turns red and the walk begins.
5. Radius and speed can change while walking and take effect at once, as long as the circle being edited
   is the one being walked.
6. Tap **Stop** to end it.

**Saved places**
- **Save place** stores the center and radius. The default name is `Place N`, one past the highest number in use.
- **Saved places** lists them. Tap a name to select it (switches to Circle, moves there and applies the
  radius); tap the delete button to remove it.
- Saving under an existing name replaces it.

---

## Route mode: follow a route
Tap waypoints on the map in order; the walker follows the line through them.

### Drawing a route
<img src="docs/screenshots/route-waypoints.png" width="270" alt="A route with numbered waypoints">

1. Tap **Route**.
2. Tap waypoints on the map in order. Each dot shows its number; point 1 is the green start.
   You can also tap a landmark and pick **Add waypoint**.
3. **Undo** removes the last point, **Clear** removes all of them.
4. The status shows the total length and how long one pass takes.

### End modes
| Option | Behavior |
|--------|----------|
| **Once** | Stops at the last waypoint and holds the position there until you tap Stop. |
| **Back & forth** | Turns around at the end and walks back, over and over. |
| **Loop** | Walks from the end back to the start and keeps going round. |
| **Random** | Treats the waypoints (at least 3) as the outline of an area and sweeps all of it in one stroke: passes 10 m apart, mostly long back-and-forth runs along the longest side, never crossing or repeating itself, ending back at the start and going round again. The walk starts near the first waypoint. The status shows the area and the length and time of one round; the red line on the map shows the sweep while walking. The area needs room for at least one 20 m square. Parts joined only by a strip narrower than that are swept one after another, with a straight leg between them that is walked both ways. |

A route needs at least 2 waypoints to start, 3 for Random.

### Saved routes and places on the map
Every saved route and place is always drawn on the map in teal, in every mode.
- **Tap one to select it.** It turns orange and the app switches to Route or Circle mode. **Start walks the
  selected one.**
- **Edits save themselves.** While a route is selected:
  - **Move a point**: long-press it and drag.
  - **Delete a point**: tap it, then **Delete point**.
  - **Add a point**: tap the map within 30 m of any of its points; the point goes into the nearest leg, or
    before the start or after the end if you tap beyond it.
  - Undo, end mode, Move and Rotate also save to it. Removing every point keeps its last saved version;
    delete a route from the Routes list.
- **Tap farther than 30 m away** from the selected route to let go of it.
- While a selected place is shown, the Radius slider saves to it; tapping elsewhere picks a new center and
  lets go of it.
- Clear, Cut, Paste and Shapes replace what the editor shows without touching the saved route.
- A new route you are drawing keeps taking taps, even on top of saved ones; Save it (it then becomes
  selected) or Clear it to select another.
- Points of an unsaved route can be dragged and deleted the same way.

### Saving and loading
- **Save** stores the route with its end mode and stroke breaks. The default name is `Route N` (one past the
  highest number); for a route made with Shapes it is the shape's name or `Text <your text>`.
- **Routes** lists saved routes with their point count, length and end mode. Tap a name to select it and zoom
  to it; tap the delete button to remove it.

### Shapes: generated shapes and text
<img src="docs/screenshots/shapes-dialog.png" width="270" alt="The Shapes & text dialog">

**Shapes** builds a route centered on **the middle of the map as it is now**, replacing the current waypoints:

| Shape | Settings | Default end mode |
|-------|----------|------------------|
| Spiral | Radius, rotation | Once |
| Triangle / Pentagon / Hexagon | Radius, rotation | Loop |
| Text | Letter height, rotation, text, letter pitch | Once |
| Circle tour | Circle centers you place on the map (innermost radius, number of circles, spacing; default 15 m and 35 m) | Loop |

- Radius or letter height can be 5 to 5000 m. Rotation is in degrees, clockwise; at 0 the first vertex
  points due north, and text reads west to east.
- Text supports A–Z and 0–9 (lowercase becomes uppercase); a space leaves a gap. Each letter is one stroke,
  and the walker jumps from one letter to the next instead of drawing a joining line.
- Letter pitch is the distance from the start of one letter to the start of the next, 1 to 10000 m; leave it
  blank for the default (0.75 × the letter height). Below half the letter height, letters overlap.
- The dialog remembers the last shape and every field.
- Points on curves (spirals and the circles of a circle tour) are about 5 m apart, never closer. A spiral much
  smaller than that keeps little more than its two ends.

<img src="docs/screenshots/circle-tour.png" width="270" alt="A circle tour around five centers">

**Circle tour** builds one closed, single-stroke loop around circle centers you place by hand:
1. Shapes › **Circle tour**, set the circles, then Create. The panel switches to **Cancel / Clear / Create tour**.
   - **Innermost circle radius** (1–1000 m, default 15 m)
   - **Number of circles**, spreading outward from the innermost (1–10, default 2)
   - **Spacing between circles** (1–1000 m, default 20 m), so the default circles are 15 m and 35 m
2. Tap the map to place circle centers; each shows its circles. Tap a center again to remove
   it. Tapping a landmark puts a center exactly on it. **Clear** removes all centers.
3. Pan and zoom so the centers you want are **visible on the map**; centers outside the view are left out.
4. Tap **Create tour**. **Cancel** leaves without changing the route.

Circle centers are their own kind of point, separate from landmarks and waypoints, and they are kept for
next time. Every center in view gets the circles set in the dialog. The points are visited
in the order with the shortest total length (the exact best order for up to 8 points, a very good one beyond).
The walk starts on the innermost circle. At each point the walker arrives on the innermost circle at the spot
facing the previous point, walks it all the way round, steps straight out to each larger circle in turn and walks
it round too, walks the outermost on to the spot facing the next point, and heads straight for the next point's
innermost circle. After the last point it walks straight back to the first,
and the loop repeats. Centers at the same spot count once. The current waypoints are replaced by the loop.

### Move, cut / paste, rotate
| Button | How to use it |
|--------|---------------|
| **Move** | The next tap on the map (or on a landmark, or a search) puts the route's center there. The button turns into **Cancel**; tap it again to give up. |
| **Cut** | Lifts the whole route into the clipboard and clears the editor. |
| **Paste** | The next tap or search places the clipboard's route centered there, with its end mode and name. The clipboard is kept, so the same route can be pasted many times. |
| **Rotate** | Turns the route around its center. Drag the slider or type an angle (clockwise, negative for counter-clockwise, beyond ±180 is fine) with a live preview; **OK** keeps it, **Cancel** restores it. |

Moved and rotated routes keep their size and shape in meters.

---

## Landmark mode: landmarks and favorites
<img src="docs/screenshots/landmarks-map.png" width="270" alt="Landmarks with favorite icons on the map">

Landmarks are places you mark. They are always shown on the map, in every mode, and can serve as a circle
center, a waypoint, or the target of a move or paste.

### Adding a landmark
1. Tap **Landmark**.
2. Tap the map (or search a place; its name becomes the default) and enter a name. The default name is
   `Landmark N` (one past the highest number).
3. The landmark goes into the **active profile** (see [Profiles](#profiles-export-and-import)). Reusing an
   existing name moves that landmark, keeps its favorite category and profiles, and adds the active profile.

### Tapping a landmark on the map
Opens a menu with, depending on the mode:
- **Set as center** (Circle) / **Add waypoint** (Route). While walking, Set as center moves the walk to that
  landmark at once, no Stop and Start needed.
- **Add to favorites** or **Change favorite category**
- **Remove from favorites** (for favorites)
- **Profiles… (…)**: the profiles it is in; check one or more
- **Delete**

### Favorite categories
<img src="docs/screenshots/favorite-category.png" width="270" alt="Choosing a favorite category">

Favorites are drawn larger, with their category's symbol and color:

| Symbol | Category | | Symbol | Category |
|---|---|---|---|---|
| ★ | Star | | ♣ | Club |
| 🌸 | Flower | | ♦ | Diamond |
| 🍄 | Mushroom | | ♠ | Spade |
| ♥ | Heart | | 🍀 | Clover |
| 💎 | Gem | | 🚩 | Flag |

Favorites added before categories existed become ★ Star.

### Landmarks list
**Landmarks** opens the list:
- Filters at the top: **All**, **Favorites**, and one per category in use.
- Order: favorites first, grouped by category, then the rest.
- Tap a name to close the list and jump to that landmark.
- Tap the symbol on the right (☆ when it has none) to pick a category or remove it from favorites.
- Check several and tap **Delete selected (N)** to delete them after a confirmation.

---

## Speed, random speed and GPS drift
Open the speed dialog by tapping the speed line on the panel, or Tools (⚙) › **Speed…**. Changes apply at
once, also to a walk in progress.
- **Speed**: 1 to 30 km/h, 15 km/h by default.
- **Random speed ±5 km/h** (off by default): the pace drifts up to 5 km/h above or below the chosen speed (never below
  1 km/h). A new target pace is picked every 4 to 12 seconds and approached gradually. While walking, the
  live speed is shown on the panel's speed line, e.g. `(now 13.2)`.
- **GPS drift ±2 m on routes** (on by default): imitates real GPS noise by offsetting the position up to 2 m
  to the left or right of the direction of travel. The offset holds for 4 to 6 seconds, then jumps to a new
  one; the position keeps updating at the chosen interval.
- **Heading**: the reported bearing follows the direction of travel. On a route it looks a few meters ahead,
  so it turns into corners smoothly; on a circle it is the tangent. The red arrow on the map points the same way.

### GPS update interval
Tools (⚙) › **GPS update interval…** sets how often the mocked position is sent: 500, 1000 (default),
1500, 2000, 3000 or 5000 ms. A walk in progress switches at once. Speed is unaffected: each update moves by
speed × the time actually elapsed, so longer intervals just mean bigger steps.

All of these settings (speed, radius, both switches, update interval, map type and the Shapes dialog) are
remembered across launches.

---

## Search, locate and map types
### Search
Type in the search bar, then press the keyboard's search key or 🔍:
- **Coordinates**: `25.0330,121.5654` or `25.0330 121.5654`, used directly with no network.
- **Place name or address**: looked up with OpenStreetMap Nominatim; the first hit is used.

The map moves there, and then:
- Circle mode: it becomes the center
- Landmark mode: a landmark is added, named after the search
- Route mode: if a Move or Paste is waiting, the route goes there

### Locate button
Moves the map to the phone's current GPS position (location permission needed) and drops a blue dot. If no
fresh fix comes, the last known position is used.
**Note**: while a walk is running, the phone's GPS *is* the mocked position, so that is what you get.

### Map types
| Type | Source |
|------|--------|
| Map | OpenStreetMap |
| Satellite | Esri World Imagery |
| Hybrid | Esri imagery with Esri roads and place names on top |

Tiles are cached in the app's cache folder.

---

## Editing while walking
The walk in progress is drawn in red and kept apart from the editor:
- When a route starts it is handed to the walking service and the editor is cleared, so you can draw the
  next one, save, load other routes or places, or add landmarks.
- While walking, only **speed** and the two switches change the running walk. **Radius** changes it only
  while the circle being edited is the one being walked.
- To walk a different route or circle, tap Stop, set it up, then tap Start.
- The red walk disappears when you stop. Save a route first if you want to walk it again.

---

## Notification and background running
- While walking there is an ongoing notification with the speed and the route length or radius, plus a
  **Stop** button that works from any app. Tapping the notification opens Mock Walker.
- The walking service is a foreground service holding a wake lock, so it keeps going with the screen off
  or another app in front.
- It mocks the GPS, network and (Android 12+) fused providers as well as Google Play services' fused
  location, so most apps see the same position. Stopping removes these mock sources and the real GPS returns.

---

## Profiles, export and import
<img src="docs/screenshots/profiles-dialog.png" width="270" alt="The Profiles dialog">

Routes and landmarks are kept in **profiles**, named collections such as "Default", "Taipei" or "Work".
- Every route is in one profile; a landmark can be in one or more (landmark menu › **Profiles…**).
- **Default** always exists. Everything saved before profiles existed is in it.
- Saved places (circles) and Circle tour centers are not part of profiles; they are always shown.

**Tools › Profiles…** lists the profiles with how many routes and landmarks each has:
- **Check** a profile to show its routes and landmarks on the map and in the Routes and Landmarks lists;
  uncheck to hide them. When several are shown, the Routes list says which profile each route is in.
- **Active** is where new routes and landmarks go. The active profile is always shown.
- **Delete** removes a whole profile (not Default): its routes are deleted, and its landmarks too unless
  they are also in another profile, where they stay.
- **New profile** adds an empty one.

**Tools › Export routes & landmarks…** saves one JSON file. Check one or more profiles (the shown ones are
checked to start with), tap Export and choose where to save it. The file holds the routes of the checked
profiles and every landmark in any of them.

**Tools › Import routes & landmarks…** opens such a file and asks where its contents go:
- **Into a new profile** (named after the file; you can change the name), shown next to your own, or
- **Into an existing profile**.

Importing never replaces anything. A route whose name is already used in that profile, or a landmark whose
name is used elsewhere, gets a numbered name such as `Route 1 (2)`. A landmark with the same name at the same
spot (within 1 m) is the same place: it is simply added to the profile. Broken entries in the file are
skipped and counted; a file that is not a Mock Walker export is refused with the reason.

The file is plain JSON:

```json
{
  "format": "mockwalker",
  "version": 1,
  "routes": [
    { "name": "Morning loop", "endMode": "LOOP", "points": [[25.0330, 121.5654], [25.0340, 121.5660]], "breaks": [] }
  ],
  "landmarks": [
    { "name": "Station", "lat": 25.0478, "lon": 121.5170, "category": "FLAG" }
  ]
}
```

`endMode` is `ONCE`, `PING_PONG`, `LOOP` or `RANDOM`; `category` is optional (`STAR`, `FLOWER`, `MUSHROOM`,
`HEART`, `CLUB`, `DIAMOND`, `SPADE`, `CLOVER`, `GEM`, `FLAG`); `breaks` lists the waypoints that start a new
stroke.

---

## Data storage
- Places, routes, landmarks and profiles are stored as JSON in the app's SharedPreferences, on the phone
  only; nothing is uploaded unless you export a file and share it yourself.
- Uninstalling the app or clearing its data deletes them all.
- The network is used only for map tiles and place search.

---

## FAQ
**Start shows "Mock location unavailable"**
Mock Walker is not yet the mock location app; see step 2 of [One-time setup](#one-time-setup).

**Another app's location doesn't change**
Check that Mock Walker's notification is showing (it is walking), then close and reopen that app. A few
apps detect mock locations.

**Search finds nothing**
Place search needs a network connection. Coordinates (`lat,lon`) always work.

**The Text shape produces nothing**
Text supports only A–Z and 0–9.

**The locate button goes somewhere odd**
While walking, it finds the mocked position. Tap Stop first.

---

## Development: build and checks
- Open this folder in Android Studio (Koala or newer), let Gradle sync, and run it on a phone or emulator.
- Command line: `./gradlew assembleDebug`; the APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

**Checks**: `./check.sh` runs what CI runs on every pull request: debug build, unit tests, ktlint and Android
lint. Lint and Kotlin warnings fail the build; `./gradlew ktlintFormat` fixes most style findings.

**Tests** (`app/src/test`, run on the JVM)
- Seeded property tests for geometry, rotation, routes and shapes
- `RouteDraft`: the route editor's state and its invariants
- `Store` / `Prefs`: reading and writing, and compatibility with older saved data
- `PanelLayoutTest` (Robolectric): measures that in Route mode the panel plus the search bar take at most
  half the screen height

**Code layout** (`app/src/main/java/com/example/mockwalker`)
| File | Contents |
|------|----------|
| `MainActivity` | The screen, map drawing, controls, start and stop |
| `MockLocationService` | Foreground service that advances at the chosen interval and sends the mocked position |
| `RouteDraft` | The route being edited, its breaks, the clipboard, a pending move or paste |
| `RoutePath` / `AreaCoverage` / `Motion` | Sampling along a route, the sweep that covers an area, random speed and GPS drift |
| `ShapeGen` / `ShapesDialog` | Spiral, polygon and text routes and their dialog |
| `PathTransform` / `GeoMath` | Move and rotate, great-circle distance and bearing |
| `LandmarksDialog` / `FavCategory` | Landmark list and favorite categories |
| `MapLayers` / `MarkerIcons` / `Geocoder` | Base map and satellite layers, marker drawing, search |
| `Store` / `Prefs` / `Naming` | Saved data and settings, automatic numbering |
| `ProfileOps` / `Transfer` | Profile visibility, deletion and merging; the export file format |

---

## How it works
`MockLocationService` is a foreground service. At each update (every second by default, see
[GPS update interval](#gps-update-interval)) it advances by speed × elapsed time:
- On a circle the angle grows by speed ÷ radius × dt.
- On a route it moves that distance along the polyline.
- In Random mode `AreaCoverage` turns the outline into a spanning-tree coverage loop (10 m passes) that is walked like a looped route.

It then sends the position to each provider with `LocationManager.setTestProviderLocation`, and to Google
Play services with `setMockLocation`.
