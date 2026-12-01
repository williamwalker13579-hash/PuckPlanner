# Puck Planner (Android)

A small native Android app for tracking NHL games and daily profit/loss.

## Features
- Pulls the NHL schedule for a selected date from `https://api-web.nhle.com/v1/schedule/{date}`.
- Navigate one day at a time and refresh the schedule.
- Mark games as Skip, Assists, and/or Line Combos. Assists and Line Combos can both be selected; Skip is exclusive.
- Manually enter one daily net P/L amount.
- All-time, monthly, and yearly totals plus a daily history.
- Saves classifications and P/L locally on the device using SharedPreferences. No account required.

## Build on Windows
1. Install Android Studio (current stable version).
2. Unzip this folder.
3. In Android Studio choose **Open** and select the `PuckPlanner` folder.
4. Let Gradle sync finish. Use JDK 17 if Android Studio asks.
5. Connect your Android phone with USB debugging enabled, or create an emulator.
6. Press **Run**. To create an installable APK, choose **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
7. Android Studio will show the APK location when the build completes.

## Notes
- Schedule data is fetched live from the NHL's public web API. This is an undocumented endpoint and may change without notice.
- Internet access is needed to load schedules. Saved game labels and P/L remain on the phone.
- Times are shown in the phone's local timezone.
- This project is a first working version; it has not been compiled or device-tested in this environment.
