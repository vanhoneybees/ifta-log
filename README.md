# IFTA Log

Offline Android app for an owner-operator's IFTA fuel and distance records. Photos and numbers stay on the device. The app has no network permission and does not file a return.

## What you log

At each fuel stop, take three photos:

- the pump display
- the odometer
- the receipt

Then enter the date, seller name and address, jurisdiction, fuel type, volume, amount paid, and odometer. The purchaser name is copied from Settings onto the record.

A trip is the distance record: origin, destination, route, beginning and ending odometer, and miles in each state or province. Miles can be marked non-taxable. From a saved fuel stop you can start a trip already filled with the miles since the previous reading.

## Quarter worksheet

For one fuel type and one quarter the app builds the figures used on an IFTA return:

- miles are totaled by jurisdiction, then rounded to the nearest mile
- gallons are totaled, then rounded to the nearest gallon
- average mpg is rounded total miles divided by rounded total gallons, to two decimals
- taxable gallons are the jurisdiction's rounded taxable miles divided by that mpg, rounded to the nearest gallon
- gallons with no receipt photo stay in total fuel and are excluded from tax-paid gallons
- a missing receipt does not create a tax credit by itself

You type the tax rate per US gallon from that quarter's IFTA rate sheet. Rates are not shipped with the app, because they change every quarter. Bulk-tank fuel is not tracked.

Records are kept until you delete them. IFTA expects you to keep them for four years.

## Build

Open the project in Android Studio, or from a machine with JDK 17 and Android SDK 36:

```bash
export ANDROID_HOME="$HOME/android-sdk"
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew :core:test
./gradlew :app:assembleDebug
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`.

`:core` is plain Kotlin. It holds jurisdictions, unit conversion, validation, the worksheet math, and the CSV text. Those tests do not need the Android SDK.
