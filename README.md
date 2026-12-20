# Daytether

Daytether is an offline routine planner for individuals and families. The Android and iOS hosts open the same Compose app. The app stores the plan on the device and schedules local reminders. The [product discovery](docs/Personal-Health-Discovery-ML.md) describes the personal and family use cases.

## App and build structure

| Project | Responsibility |
| --- | --- |
| `androidApp` | Android application, manifest and activity. Depends on `:shared`. |
| `iosApp` | Xcode host. Imports the existing static `Shared` framework and presents its view controller. |
| `:shared` | Composition root for navigation, feature entry points, and wiring domain ports to local adapters. Owns the only exported iOS framework. |
| `build-logic` | Included Gradle build with three conventions for KMP libraries, Compose libraries, and features. Library targets are Android, iOS arm64 devices, and iOS arm64 simulators. |

## Core modules

| Module | Owns |
| --- | --- |
| `:core:model` | Identifiers and shared value types for people, routines, individual occurrences, caregiver assignments and records. |
| `:core:domain` | Use cases and interfaces for repositories, scheduling, device measurements and sharing. Owns recurrence, quiet hours, one-day overrides and confirmation rules. Exposes the model types. |
| `:core:data` | Versioned local persistence and atomic replacement of the saved plan. Separates the time an event occurred from the time it was recorded. |
| `:core:notifications` | Platform scheduling, cancellation, permission status, alarm capability and notification-action delivery. |
| `:core:health` | Health Connect and HealthKit integration for optional steps and active-energy readings, including availability and source information. |
| `:core:sharing` | Preview, export and import of a chosen family update. Includes its timestamp and the person it concerns. |
| `:core:designsystem` | Shared visual theme, typography and colors. The existing app now uses the theme from this module. |
| `:core:ui` | Reusable accessible components such as person selectors, time fields and status labels. |

## Feature modules

| Module | Owns |
| --- | --- |
| `:feature:onboarding` | Select one or more focuses, set each routine’s time and notification preference, and choose shared quiet hours. |
| `:feature:today` | Next action and today's personal and assigned family tasks. Opens other flows through navigation callbacks. |
| `:feature:planner` | Create and edit routines, appointments, recurring series and individual exceptions. |
| `:feature:week` | Browse upcoming occurrences by day, including shifts and days off. |
| `:feature:tracking` | Record hydration, meals, sleep and activity. Show device measurements and distinguish estimated active energy from food energy. |
| `:feature:reminders` | Choose notification or alarm behavior, inspect permissions and manage reminders. |
| `:feature:family` | Household members, partner plans, caregiver assignments and handoffs. |
| `:feature:childcare` | Child-specific vaccination appointments, visit outcomes and confirmed records for a prescribed medicine or vitamin. |
| `:feature:history` | Timeline, corrections and summaries of recorded events per person. |
| `:feature:profile` | Personal preferences, units, privacy, manual export and deletion controls. |

A new sport or custom habit fits in planner and tracking. The same model supports “went for a walk” and “played badminton for 40 minutes.” A child's dose record belongs in child care because knowing who gave it, to which child, and when matters.

## Dependencies and source sets

Features get domain, design system and UI through the feature convention. Domain exposes model with `api`. Data, notifications, health and sharing implement the ports defined in domain. Features can take a use case or callback from the app shell without importing another feature or a platform adapter. The shared shell assembles the concrete dependencies for both hosts.

Put shared behavior in `src/commonMain/kotlin`, Android adapters in `src/androidMain/kotlin`, Apple adapters in `src/iosMain/kotlin`, and shared tests in `src/commonTest/kotlin` inside the owning module. Android namespaces follow module paths, for example `com.personalhealth.feature.childcare`. Versions and SDK levels come from `gradle/libs.versions.toml`.

## Using the app

Choose English, Malayalam, Arabic or Hindi on the welcome screen. **Get started** opens a two-step setup. Select reminders, review the suggested times and create them. Your name is optional. **Skip intro** goes straight to Today. Use the dedicated setup for medicine, appointments, exams, assignments and diet plans. You can add more routines later from **Today** or **Plan**.

**Today** shows upcoming and overdue reminders. Expand a reminder to complete it, snooze it, skip an eligible occurrence or share it. **Break reminders** offers specific times or intervals during work. **Plan** includes the weekly view. **Family** lets you add people, plan care and share individual updates. **Me** contains language, appearance, reminder settings, history and local backup controls.

Under **Me → Manage data**, **Export full backup** saves the complete on-device plan as a JSON file, including family profiles, routines, reminder settings, notes and recorded history. **Import backup** lets you choose a Daytether backup and review its contents before replacing the current plan. Notification permissions and device-specific alarm sound choices are managed by Android or iOS and may need to be set again after a restore. **Share recorded history** remains a separate text-sharing option.

On Today, expand a scheduled item to log it. The options menu shows when a snoozed reminder will return. The progress ring counts completed reminders and shows skips separately. Early completion asks for confirmation with the person, date and time. Skip becomes available when an eligible reminder is due. **Undo skip** restores the most recently skipped occurrence and its previous snooze time.

The **Add a routine** button on Plan and Today opens the editor. Tap **Choose a type** to browse 32 presets and a custom option across daily life, movement and fitness, work and study, mind and downtime, family and home, and health care. Search by type or suggested activity, or use a search with no matches as the name of a custom routine. For a child, health care appears first.

To schedule one glass of water six times a day, open **Plan → Add a routine → Choose a type → Water → Times per day → 6 times**. Set the first and last reminder. An 8:00 AM to 6:00 PM range gives six reminders, two hours apart. Under **Your reminder times**, tap any time to edit or remove just that reminder. **Add a custom time** keeps the other times intact. Changing the count or range, or selecting **Space evenly**, redistributes the times. Tap **Use 6 times** to apply the draft. Repeat days and quiet hours apply to these reminders. **Times per day** is also visible when setting up Water during onboarding.

For a student, choose **Work & study → Exam** or **Assignment deadline**. Enter the name, date and time. By default the app sends a notification at 6:00 PM the day before and a reminder at the event. Change the number of days, the advance time, or add a second notice minutes before. Choose **Off** to save the date alone or **Notification** for ordinary reminders. For exams, **Alarm before exam** defaults to 30 minutes beforehand. Adjust **Ring before the exam** or switch off the quiet notification at the start. For assignments, **Ringing alarm** rings at the submission deadline. You can still save the event if an advance notice has passed. Advance notices open the saved event and use the same privacy preference as other reminders. Student reminders keep their time during quiet hours and paused days. Use **Plan → Student deadlines → Record submission** to record an assignment early and cancel its remaining notices.

For a nutrition schedule, choose **Daily life → Diet plan**. Name the plan and tap **Add food or drink**. Pick an occasion, set a reminder time and add instructions. Use **Add another time** for a drink or meal you want more than once. Tap a time directly in the list to edit it. Items at the same time are grouped in one reminder. **Add a substitute** saves alternatives for that item. From its row on Today, use **More options → Log meal or substitute** to record what you ate or drank. The choice applies to that occurrence. Set daily or selected weekdays, a start date, an optional end date, and the alert style. Today shows the individual meals. Their instructions are available when logging, and detailed notifications follow your privacy settings.

Choose **Meals** during onboarding or under **Daily life** in the routine editor. Select Breakfast, Lunch, or Dinner and tap its time to edit it. Each selected meal gets its own routine and food-energy log. The meal name appears in notifications when notification details are enabled. For shift meals or snacks, use **Use a custom meal instead**.

Under **More schedule settings → Repeat**, choose **Once**, **Every day**, or **Choose days**. Tap individual weekdays, or use the Weekdays and Weekends shortcuts. Changes take effect when you save.

**Went to bed** on Today records the time a person went to bed. Use **Finished winding down** for a bedtime routine completed before bed. **Woke up** records the actual waking time. The sleep log appears on Today for the device owner, on Family for the selected person, and in History. It shows elapsed time between a bedtime and the next recorded wake-up on the same or following day. If the owner opens Daytether again after a scheduled bedtime, the sleep log keeps the latest open on this device. When there is a later wake-up, the log can show the interval from that open. An app open cannot establish sleep onset or duration. Tracking stops at a logged or scheduled wake-up, or after 12 hours when no wake-up is scheduled. Change this under **Me → Note when I open this app after bedtime**.

**Today** counts down to the next routine and shows both ends of a scheduled window. **Coming up** shows the next three open reminders after today, including later one-off events. Use a routine’s completion button to record the current date and time. Early completion asks for confirmation. Use **Record with details** for a different time, amount, caregiver or note.

Open **Today → Break reminders** and choose **At set times** to schedule multiple breaks on selected days. Choose **During work** to start an interval timer or set up regular work hours. The preview shows the first alert and explains when quiet hours block a session.

The background follows the device owner’s personal routines. Sage in light mode and pine in dark mode mean every routine due so far today has been logged as done. From 8:00 PM local time, fewer than 25% of due personal reminders completed gives a soft rose tint in light mode or muted garnet in dark mode. The rose palette also appears after two consecutive scheduled days with no completions while today has none. Other days use pearl in light mode and graphite in dark mode. Family members, clinical routines, and paused days do not count. A reminder window runs until its end time.

**Today → Device activity** and **Me → Device activity** show the phone owner's steps, active calories and last successful read time. Tap **Read activity** once to connect. The card then reads on opening Today or Me, on returning to the app, and every five minutes while either screen is active. **Refresh** requests an immediate update. Open **Activity history** to view steps or active kcal by week and tap a day to inspect its total. The app saves available daily totals on this device and can read the previous 29 days from the connected provider. A dash means the device has no value for that metric. Under **Family**, select a person to see their next routine and use **Family options (•••) → Family updates** to share or import a dated plan. Tap a member’s avatar to choose, replace or remove their photo. A family update includes a summary and an app link that opens a preview. The recipient can save the update or paste the message into **Family updates**. An empty profile offers **Add a routine** for that person.

Times throughout the app use a 12-hour clock with AM and PM. Editors keep Cancel and Save together above the keyboard. Each reminder time has its own picker.

Routine times can follow a daily clock time, a time window, or a confirmed wake-up. A time window reminds at its start. A vaccine date comes from the caregiver’s card or clinic. The preparation reminder is optional. The dose log stores the supplied instructions, actual time, caregiver and recording time. Imported family updates remain snapshots. Creating a reminder from an update requires a separate save.

To check delivery on your device, open **Me → Reminder settings → Try a reminder** and tap **Test notification** or **Test alarm**. The preview is scheduled for about ten seconds later. You can cancel a queued test from the same screen or lock the device to check its presentation. Test actions leave daily progress and care records unchanged.

Android uses app-private atomic file storage. iOS uses an atomically written Application Support file with data protection and backup exclusion. Routine notifications use a rolling queue of up to 60 entries. Opening the app replenishes it, and Android also replenishes it on delivery and system restart. Timing and visibility depend on OS notification settings. Choose **Off**, **Notify** or **Ring** for each routine. A ringing Android reminder uses the alarm audio stream and offers a full-screen view when permission is granted. iOS 26 and later uses AlarmKit when authorized. Earlier supported iOS versions and alarms outside the native queue use a local notification with a 29-second sound. The **Actions** button on an iOS alarm opens the shared alarm screen. **Stop alarm** silences this occurrence. **Manage routines** opens Add, Edit or a confirmed removal. Clinical records require a review. Enable the optional live countdown under **Me → Reminder settings**. Select **System**, **Light** or **Dark** under **Me → Appearance**. Optional readings use platform Health Connect on Android 14 and later or Apple HealthKit on iOS. A physical iOS build needs a signing profile with the HealthKit capability.

## Implemented flows

| Step | First working flow | Completion check |
| --- | --- | --- |
| 1. Personal routine | Create a person and one lunch routine, save it locally, and display the next occurrence on Today. | Closing and reopening the app offline preserves the routine. Changing today's time preserves tomorrow's plan. |
| 2. Local reminders | Schedule one occurrence per device. Wire Done, Snooze and Skip to the same use cases as Today. | Changing the schedule cancels stale alerts. Reopening the same action records it once. The agenda remains usable with notifications disabled. |
| 3. Family and child care | Add a child, assign a caregiver and enter the date from a vaccine card. Separately record a prescribed dose with the person and actual time. | Rescheduling a visit preserves its history. Dismissing a reminder leaves the dose unconfirmed. Each child has a separate record. |
| 4. Family handoff | Share a selected appointment or recorded event with its timestamp. | The preview includes only the selected person's information. A second device with an old copy shows the last known update and asks for confirmation. |
| 5. Tracking and review | Add manual logs, weekly history and optional device readings. Base timing suggestions on confirmed personal logs. | Missing sensor data appears as unavailable. A suggested schedule change takes effect after the person accepts it. |

The foundation uses local storage and device services. A cloud identity, remote analytics SDK and card scanner can be evaluated separately if a future flow calls for them. Clinical dates and dosage instructions come from the caregiver's record or clinician.

## Build and verify

Open the project root in Android Studio and sync Gradle. On macOS with Xcode installed, run these from the project root.

```sh
./gradlew projects
./gradlew :androidApp:assembleDebug :shared:testAndroidHostTest
./gradlew :shared:linkDebugFrameworkIosArm64 :shared:linkDebugFrameworkIosSimulatorArm64
./gradlew :shared:allTests :core:data:allTests
open iosApp/iosApp.xcodeproj
```

### Mobile UI checks

With a disposable Android emulator running on API 29 or later, run the Android suite in its own application ID. This keeps the test plan separate from an installed copy of Daytether.

```sh
./gradlew -PisolatedUiTests=true :androidApp:connectedDebugAndroidTest
```

The Android and iOS simulator journeys exercise setup, navigation, weekly progress, reminder preferences, meals, breaks and appearance in English, Malayalam, Arabic and Hindi. They use in-memory plans. The iOS tests also exercise enlarged Malayalam text and a two-person weekly report.

Android delivery tests can skip when notification or full-screen access is unavailable. Check the skipped count before treating delivery as verified. On a physical phone, also check the lock screen, Do Not Disturb or Focus, Live Activities or live updates, backup file selection and contact sharing with a test profile.
