# Serenity design

A launcher for someone with ADHD and a bad memory. The loudest thing on screen is the one thing to do now.
Code uses only the tokens below. Glass, colours, type, motion and controls come from serenity-kit, which all the apps share, and its own `DESIGN.md` has the rules for every app. `Theme.kt` adds what only Serenity has: the clock and task sizes, the other fonts and the colours of icons.

## Principles

1. One thing is big. Everything else is quiet.
2. Never make the user wait, except on purpose (the pause screen).
3. The way back to the task is always the easiest button.
4. Reach first: menus, apps and search sit in the lower half.
5. Simple on the surface, depth in settings.

## Type

Google Sans Flex by default, roundness axis at 100. Sizes in sp, tracking in em. The sizes and weights below are the defaults: the user can change the font (everywhere or for the clock only), the thickness and the size in Settings.

| Token | Size | Weight | Tracking | Use |
|---|---|---|---|---|
| `clock` | 128 | 700 hours, 300 minutes | -0.045 | Clock beside the task |
| `clockTall` | 158 | 600 hours, 300 minutes | -0.045 | Clock-first layout |
| `title` | 68 | 700 | -0.045 | Drawer category, settings page, pause question |
| `now` | 47, 38, 30 by length | 700 | -0.03 | The one task |
| `head` | 43 | 700 | -0.03 | Cards, sheets, top search hit |
| `name` | 31 | 700 | -0.03 | App name in the menu |
| `section` | 24 | 700 | -0.02 | Settings section |
| `large` | 21 | 500 | 0 | Short tasks, search hits |
| `body` | 18 | 500 | 0 | Rows, buttons |
| `small` | 14 | 400 or 500 | 0 | Icon labels, row details |

Sentence case everywhere. Buttons say what they do. Page titles shrink to fit instead of breaking inside a word.

Other fonts: Google Sans, Inter, Manrope, Outfit, DM Sans, Nunito and Quicksand (cozy), Lexend (easier reading), or a file of the user's own. Their licences are in `app/src/main/assets/licences`, and that of Google Sans Flex is in the kit.

## Space and shape

- Spacing steps: 4, 8, 12, 16, 20, 28 dp. Screen edge 28 for text, 16 for panels, 25 for the icon grid.
- Touch targets are at least 44 dp.
- Icons: size, space between them, symbol size, roundness and names are user settings. Space side to side moves only the icons, around the middle, and stops before they touch a widget or the screen edge. Rows are shared with the widgets and move down when they get closer.
- Radii: icon 24 (user setting), card 32, sheet 36, pill = half the height.
- Grid: 4 columns by 8 rows on every page, counted from the top. Widgets have a radius of 32.

## Colour

- White text. Secondary text is white at 78%.
- Accent: the colour that stands out most in the wallpaper, moved to a readable lightness. Strength is measured from grey to pure, not as saturation, so near-black pixels with a trace of blue do not count. Black, white, grey and sepia wallpapers get a neutral silver-blue. The user can override it with the wheel.
- Text on the accent is black or white, whichever has more contrast.
- Scrim over the frosted wallpaper: `#0A0E14` at 34% for the drawer, 45% for menu, pause and settings.

## Glass

1. Shrink the wallpaper to 1/10 size, blur it once, brighten it. Keep that one small bitmap.
2. Each panel draws the matching region of that bitmap, so it lines up with the wallpaper behind it.
3. Add a white fill at 13% (user setting), then a 1 dp edge: white 34% at the top falling to 9% at the bottom.

- **Off:** flat `#1C2430`, no bitmap.
- **Real wallpaper on new phones:** Android 13 and later hide it from apps. What is set in Serenity is also kept there, so the glass can be made from it for as long as it is the wallpaper.
- **Live or unreadable wallpaper:** the same recipe over a soft gradient made from the wallpaper's three main colours.
- **Liquid:** Android 13 and later only, and the default there. On home the pane is clear in the middle and bends the wallpaper over a rim of 30 dp, or 42% of its shorter side. Colours split a little towards the corners, and the edge is lit where it faces the light or turns away from it (`Lens.kt`, formulas from Backdrop by Kyant). Over blurred pages the same lens uses the frosted picture. Refraction, Rim, Vibrancy, Rainbow, Shine, Blur and Milkiness can be set, apart from the two sliders of frosted glass.
- **Liquid everywhere:** search bar, menus, folders, edit buttons, switches, choice pills, the picked category and messages use the same lens. Shapes that flow into each other share one lens over their joined outline. Main buttons are glass with 76% of the accent in it. Solid on purpose: the red remove area, and the panel under a wallpaper preview, where glass would still show the old wallpaper.
- **Zoom:** from Android 12 on, many phones show the wallpaper about 10% larger behind home. The glass and the preview use the phone's own value, so lines meet at the edge of a pane.
- **Bright wallpapers:** the glass is darkened to 42% lightness on average, and home gets a shade of up to 42%, so white words stay readable. The shade can be turned off. Glass behind words also holds back its brightest parts: above 46% lightness only 30% of the rest is kept.

## Wallpapers

Tiles in the shape of the screen, three in a row, the user's own photo first. A tap shows the wallpaper over the whole screen before anything is set, and a photo can be moved and zoomed there. Fourteen come with Serenity. Eight are pictures (`res/raw`, 1440 x 3200, under 250 KB each): folded sheets or thick glass, one light, one calm background in neighbouring colours, few large shapes. They get a little noise after scaling, so dark parts show no bands. Six plain ones are drawn in code (`Walls.kt`).

## Sliders

A 14 dp track with a small white pill. Held, the pill swells into clear glass that magnifies the track behind it: the colour ends in a round front inside, the rim catches light, and the glass stretches as it is pulled and gives a little past the ends. It never jumps under the finger.

## Motion

Springs only, always interruptible, scaled by the speed setting.

| Token | Damping | Stiffness | Use |
|---|---|---|---|
| `glide` | 1.00 | 400 | Pages and category tabs. Never past the goal |
| `swift` | 1.00 | 640 | Drawer and search |
| `rise` | 0.84 | 340 | Settings and other full screens, cards, coming back home |
| `follow` | 0.82 | 380 | Settings pages moving sideways, sizes |
| `pop` | 0.62 | 520 | Menu, press release, icon drop, new task rising |
| `calm` | 0.90 | 200 | Pause screen, coming-back card |
| `ease` | 1.00 | 150 | Home shrinking for editing |
| `front`, `back` | 0.72, 0.78 | 900, 260 | The two ends of a drop |

- Press: scale to 0.93 at once, release with `pop`, plus a light tick on hold and drop.
- Drags follow the finger 1:1 and resist past the edge at 30%. A flick (160 dp/s or more) goes one step on from where things were already heading, so quick flicks add up. Slower swipes go where they would coast to in 0.3 s.
- A flick into `glide` or `swift` is slowed to what the spring can still stop, so nothing swings past and comes back.
- Springs run to within 0.04 % of their goal. Compose's own 1 % is a visible jump on something as wide as the screen.
- Nothing only fades. A screen comes up from below and grows from 0.9, a card wells up from the bottom edge.
- A widget is held for 0.44 s before editing starts, and sinks to 0.95 meanwhile. An icon's menu needs 0.38 s.
- With the system's animations off, everything jumps to its end state.

### Drops

Controls and glass that move do it like water (`Liquid.kt`). Text, lists and the pause screen never do.

- Switch knobs, choice pills, category highlight and page dots have a front that hurries ahead and a back that follows. The longer they get, the thinner.
- Two shapes that come close join in a neck, which thins out and snaps: page dots, a menu or folder pulled out of its icon, the settings button dripping off the search bar, two icons about to become a folder, the buttons under a widget.
- A glass of water sets the water widget swaying for just under three seconds.

## Home

Everything on home sits on the same grid: apps, folders, the Serene widgets and widgets from other apps.

- **No marks on icons.** An icon with gestures looks like any other.
- **Widgets carry a line icon**, in the accent colour where it names the content.
- **Focus** is the clock, what's next, the one task and the other tasks in one widget. While editing, its parts can be reordered, pulled out and dropped back by their grips. Anywhere else a drag moves the whole widget. When the widget is too small it leaves whole parts out, the task last, and never cuts one off. The date never goes with them: it moves under the clock. In the centre, the other tasks are one group with their circles in line. It has no row for adding things.
- **Time and dates open their app.** A tap on any clock opens the phone's clock app, a tap on a date or an event the calendar on that day.
- **Clock styles:** Classic, Stacked, Light, Heavy, Outline, In words, Hands, Day left. Each Clock and Focus widget also has its own side, height, size, colour and place for the date, shown on the widget itself while choosing. Outline is one line around each digit: digits built from pieces are joined before the line is drawn.
- **Every Serene widget has a page of choices**, reached by its "Edit" bubble: what it shows, how much of it, and the size of its words where it has any. The page starts with the widget as it will look. The first look is always the one it had before there were choices, and a widget can never be emptied by its choices. Choices go into setups; notes, photos and places do not. Widgets of other apps open their own page when they have one.
- **Snap to grid** is on by default. Without it things stay exactly where they are dropped, widgets can have any size, and nothing makes room. What is picked in edit mode can be brought forward or sent back when it overlaps something. Where two things newly overlap, the smaller one goes on top, so nothing gets out of reach. Turning the grid back on puts everything in a cell again, with Undo.
- **Photo and Compass** are Serene widgets too. The compass only runs while its page is in view.
- **Edit bubbles:** what a picked widget can change drips out below its lower right corner as drops, which pinch off and flow back. A filled drop is on. Removing and Done stay in the bottom bar.
- **Endless pages** is a choice, off by default. The last page then leads on to the first and back, and going to a page takes the short way round. While editing, the pages always lie in a row.
- **Page dots** are 7 dp, 17 dp apart, and a drop runs from one to the next with the finger, taking in the ones it touches. They are hidden while editing.
- **Weather** shows as much as fits: now with highest, lowest and rain, then the next hours, then whole days. A tap opens all of it. It is drawn in its own colours, or in the accent. The forecast is asked for every half hour, only while the widget is on home, and the last one stays when there is no connection. Open-Meteo and GeoNames are named under it. The place is never part of a setup.
- **Setups** are shown one at a time as a big picture of the main page on its wallpaper. They hold gestures too, unless that is switched off. Using one always keeps what was there before.
- **New users** get four questions: what comes first, what would help, which apps, easy to read. They can be skipped, and asked again from Settings.
- **Daily widgets:** To-do list, Routine, Focus timer, Water, Countdown, Brain dump, Done today. A new day starts at 04:00.
- **Small steps:** a task can be split up. Home then shows only the next step, with the task and "step 2 of 5" above it.
- **Reminders** are ordinary notifications, only within the hours the user sets, and never two at the same moment. The to-do reminder is on by default; time check and water are off.
- **Search** comes down with a swipe on home. The bar leads from behind the top edge, the apps fade in under it, most used first, and the settings button drips off its end. A small cross in the bar clears what was typed; a swipe up or Back closes it. Typing shows apps, then app shortcuts, then where else to search. Those searches are handed to the app or the browser, and a paused app pauses there too. The keyboard's button opens the first app, also before anything is typed, or the first place when no app matches. An arrow in the accent colour stands in front of that name. Rows end in a chevron, and shortcuts have their own pictures. It sits at the top because it is pulled from there.
- **The app drawer** sorts apps into Chat, Social, Games, Media, Daily, Work and Tools, one tab each, in a bar as wide as the screen. Empty ones are hidden. It has no search of its own: home has one. An app the user moved stays where it was put.
- **The menu of an icon and an open folder** never hide what is behind them. Home, the drawer, a folder or the search stay in place, blurred, and only the held icon or the folder is sharp. They fade once the blurred picture is ready, so nothing flickers. Where apps can't read the wallpaper, Android blurs it. A menu never lies over its icon: it opens above, else below, else beside it, and the icon moves aside when the menu needs its place.
- **Holding** something on home edits it. Only holding empty space opens "Make it yours".
- **Editing:** pages shrink by 16% and show the free cells. Dragging starts at once. The bottom bar becomes the place to drop things for removal. Every removal can be undone.
- **Folders:** drop an app on the middle of another. The ring grows when it would go in; further from the middle the two swap places. A folder shows its first four apps and holds twelve. A folder left with one app becomes that app.
- **Icon gestures:** the icon rolls over with the finger and its new face and name show where it leads. Letting go at the end opens it, dragging back cancels, a quick flick counts. Only icons with a double tap wait (260 ms) after a tap.

## The app's own icon
A pale glass wave over two Lagoon drops, from the same renderer as the wallpapers. It is an adaptive icon: `launcher_bg`, `launcher_fg`, and `launcher_wave` as the plain shape for themed icons. The wave stays bright, so it reads at 48 dp.

## Icons

Icon pack first. Otherwise a clean white glyph: the app's own monochrome layer, else a mask of whatever differs from the icon's background. If that gives nothing usable, the app's initial.

**Material icons** are a choice under Icons, off by default. Tiles then have a light or dark tone of the accent instead of glass, and symbols the opposite tone. Icons from a pack that are whole pictures get the same two tones. A gray accent gives gray icons.

A glyph that comes out as one solid shape gets its inside back: the icon's two or three main colours become white at 100%, 68% and 36%, brightest first. Colours that only fade into each other count as one. An icon whose picture is in its background becomes a rounded picture in the same tones.
