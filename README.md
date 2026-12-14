# IFTA Log

Offline Android app for an owner-operator's IFTA fuel and distance records. Photos and numbers stay on the device. The app does not file a return. The only network use is an optional download of an on-device text model, and only after you tap that download. Fuel records are never uploaded.

## What you log

At each fuel stop, take three photos:

- the pump display
- the odometer
- the receipt

Then enter the date, seller name and address, jurisdiction, fuel type, volume, amount paid, and odometer. The purchaser name is copied from Settings onto the record.

On the fuel screen, **Extract & Autofill** reads the three photos on the device and fills the form. You can change every value before you save. The text that was read stays on the screen so you can type anything the fill missed.

Reading is two steps, both on the phone:

1. ML Kit text recognition, bundled in the app (`com.google.mlkit:text-recognition`). It does not download a model and it does not use a cloud API.
2. A small on-device model, Qwen2.5-0.5B-Instruct at Q4_K_M (`qwen2.5-0.5b-instruct-q4_k_m.gguf`, about 490 MB, Apache 2.0), run with llama.cpp. The model returns JSON for gallons, price per gallon, total, odometer, state, date, time, seller, and fuel type. If the model is missing, too slow, or the reply is not usable JSON, the same fields are filled from the text with rules.

The model is not inside the APK. About 490 MB is too large to ship, and llama.cpp needs a file path. The app downloads the file itself from a direct HTTPS address. There is no account and no sign-in. On first use you can:

- tap **Download on-device model** and watch the progress bar, or
- tap **Choose a model file on this device** and pick a `.gguf` file you already have. The download expects `qwen2.5-0.5b-instruct-q4_k_m.gguf`.

The runtime library is arm64-v8a. On any other device, Extract keeps using the text rules.

The chosen file is cached in the app's private storage. After that, extraction does not use the network. A developer build can also drop the same file at `app/src/main/assets/models/qwen2.5-0.5b-instruct-q4_k_m.gguf`; the app copies it into the cache on the fuel screen. That asset is not part of this project.

The download URL is `FuelModelStore.DOWNLOAD_URL`. It points at a GitHub Release asset on this repository:

`https://github.com/vanhoneybees/ifta-log/releases/download/models/qwen2.5-0.5b-instruct-q4_k_m.gguf`

Publish that file as a release asset named `qwen2.5-0.5b-instruct-q4_k_m.gguf` on the tag `models`. The weights are the Qwen team's Q4_K_M GGUF of Qwen2.5-0.5B-Instruct (Apache 2.0). To host the file somewhere else, change `DOWNLOAD_URL` to that direct HTTPS link. The app does not contact Hugging Face.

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
