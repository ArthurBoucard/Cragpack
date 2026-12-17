# Store screenshots

Five screens, in English and French, Sunlight theme, from a seeded demo trip: Trips, the trip's Overview, Projects, Plan (today), Gear. They go in `fastlane/metadata/android/<locale>/images/phoneScreenshots/1_trips.png … 5_gear.png`.

Retake them when one of those screens changes. The demo data is in [demo-trip.py](demo-trip.py): the current trip starts yesterday, so Trips reads "Now · day 2/5" and the planner opens on today.

## Android (emulator, debug build)

Back up your own app data first; `pm clear` wipes it.

```sh
adb exec-out run-as app.cragpack tar cf - databases files no_backup > appdata.tar

# Play wants the long side at most twice the short side: 1080×1920.
adb shell wm size 1080x1920 && adb shell wm density 420
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0930
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false
```

For each language (`en`, then `fr`):

```sh
adb shell pm clear app.cragpack
adb shell am start -W -n app.cragpack/.MainActivity   # creates the database; wait a few seconds
adb shell am force-stop app.cragpack
adb exec-out run-as app.cragpack cat databases/cragpack.db > demo.db
python tools/demo-trip.py demo.db en                  # or fr; also sets Sunlight and the app language
adb push demo.db /data/local/tmp/cragpack.db
adb shell "run-as app.cragpack sh -c 'cat /data/local/tmp/cragpack.db > databases/cragpack.db && rm -f databases/cragpack.db-journal'"
adb shell am start -n app.cragpack/.MainActivity
```

Then take each screen with `adb exec-out screencap -p > 1_trips.png`: Trips, tap "Font winter" ("Font en hiver") for the Overview, then the Projects, Plan and Gear tabs.

Afterwards, restore the phone:

```sh
adb shell am broadcast -a com.android.systemui.demo -e command exit
adb shell wm size reset && adb shell wm density reset
adb shell pm clear app.cragpack
adb exec-in run-as app.cragpack tar xf - < appdata.tar
```

## iOS

Redo on a Mac. App Store Connect wants 6.9" screenshots (1320×2868), so the Android ones can't be reused. Seed the simulator's database the same way (the script only needs the file), then put them in `fastlane/screenshots/<locale>/`.
