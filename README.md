# Deco Calories

An art deco calorie and macro tracker for Android, in the style of [Deco Weather](https://github.com/ejl191/weather). No account, API key or ads.

## What it does

| Tab | Contents |
| --- | --- |
| Today | Calories left on a brass fan, macros against their goals, breakfast, lunch, dinner and snacks, water. Step back to any earlier day |
| Trends | Calories per day against your limit and body weight, over a week, a month, 90 days or a year, with averages |
| Goals | Weight target with a suggested daily limit and finish date, your own limit, macro split, water |
| Settings | Units, colors, your data, sources |

To add food, search, scan a barcode, photograph a nutrition label or type in your own. Star the foods you eat often and they lead the list. Any meal you have logged can be saved under a name and added again in one tap, in any portion.

## Sources

| Data | Source | Works offline |
| --- | --- | --- |
| Everyday foods | USDA FoodData Central, shipped inside the app | Yes |
| Packaged foods, by name or barcode | Open Food Facts | No, but any food you use is kept on the phone |
| Your own foods and labels | You | Yes |

Volunteers enter the data in Open Food Facts, so check it against the label. It is available under the Open Database License. USDA data is in the public domain.

To update the USDA foods, download the files named at the top of `tools/usda.py` and run it.

## Labels

Photograph the nutrition table and the app fills in a new food for you to check before it is saved. It reads US and Canadian panels, and European, British and Australian tables. If the macros do not add up to the calories, it says so, because a digit was probably misread. Reading happens on the phone, and photos are never uploaded.

## Goals and limits

The suggested limit comes from the Mifflin-St Jeor equation, your activity and 7,700 kcal per kilogram of body weight. It follows your latest weigh-in. You can always set your own limit instead.

These are estimates, not medical advice. The app never suggests less than 1,200 kcal a day for women or 1,500 for men. If your pace would need less, it keeps to that and moves the finish date. It suggests nothing for anyone under 18, or for a target below a BMI of 18.5.

Changing a goal affects today and later. Past days keep the limit they had.

## Units

Start from US, UK, metric or metric with kilojoules, then change any one: calories or kilojoules; pounds, kilograms or stone; feet or centimeters; grams or ounces; milliliters, US or imperial fluid ounces. You can also pick a different unit each time you add a food.

## Widget

Long-press the home screen, choose Widgets, then Deco Calories. It shows calories left, macros and water. You can set the metal, background opacity, frame and what it shows. It resizes from one row upward and updates as you log.

## Privacy

What you log stays on the phone, apart from the backup Android makes to your Google account if you have that turned on. Name searches and barcodes go to Open Food Facts. Google's text and barcode readers may send Google statistics about how well they work.

## Build

Needs JDK 17 or later and the Android SDK (platform 36).

    ./gradlew :app:assembleRelease                      # app/build/outputs/apk/release
    ./gradlew :core:test :app:testDebugUnitTest         # screenshots in app/build/shots

Set `LIVE=1` to also run the tests that call Open Food Facts.

`core` is plain Kotlin: foods, units, targets, label reading. `app` is the Android UI, storage and widget.

### Automatic versions

Every code change is tested. Changes on the default branch are then signed and published under [Releases](https://github.com/ejl191/art-deco-calories/releases/latest) with a higher version number, so each installs over the last. This needs a repository secret named `SIGNING_KEY`: the base64 text of a zip of the `signing/` folder. Until it is there, changes are only tested.

### Signing

Release builds are signed with the permanent key in `signing/` (`deco-calories.p12` and `signing.properties`). Git ignores that folder. Android only installs an update signed with the same key, so keep a private backup and copy the folder into the project root before building a release. Without it, the build produces `app-release-unsigned.apk`, which will not install. For testing, use `assembleDebug`.

Open Food Facts asks apps to give a contact address in the `User-Agent` header, which is in `Http.kt`. It has none now. Add one before sharing the app widely.

Typefaces are Limelight, Poiret One and Josefin Sans, under the SIL Open Font License (see `licenses/`).
