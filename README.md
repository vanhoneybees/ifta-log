# IFTA Log

Offline Android app for an owner-operator's IFTA fuel and distance records. Photos and numbers stay on the device. The app does not file a return. The only network use is an optional download of an on-device text model, and only after you tap that download. Fuel records are never uploaded.

## What you log

At each fuel stop, take three photos:

- the pump display
- the odometer
- the receipt

On the fuel screen, **Autofill** reads those photos on the device and fills the date, seller, jurisdiction, fuel type, volume, amount paid, and odometer. Check the form and correct anything it missed. The carrier name is copied from Settings onto the record. The text that was read stays on the screen.

Reading is two steps, both on the phone:

1. ML Kit text recognition, bundled in the app (`com.google.mlkit:text-recognition`). It does not download a model and it does not use a cloud API. The odometer photo is also checked for one to three rows of seven-segment digits. When those rows are clear, their numbers replace the ML Kit digits. A row labeled hours is shown and is not used as the mileage. A modern cluster stays on the ML Kit text.
2. One on-device model, chosen on the fuel screen, run with llama.cpp. It returns JSON for gallons, price per gallon, total, odometer, state, date, time, seller, and fuel type. If the model is missing, too slow, or the reply is not usable JSON, the same fields are filled from the text with rules.

The models are not inside the APK. llama.cpp needs a file path. The app downloads a file from a direct HTTPS address. There is no account and no sign-in. On the fuel screen, **AI model** opens the list. The filled circle is the model Autofill uses. **Download** saves a model and leaves the current one in use. A circle on a model that is not on the phone yet downloads it and switches to it. One model runs at a time. The list is:

- SmolLM2 360M Instruct, Q4_K_M, about 260 MB, Apache 2.0
- Qwen2.5 0.5B Instruct, Q4_K_M, about 380 MB, Apache 2.0
- SmolLM2 135M Instruct, Q4_K_M, about 100 MB, Apache 2.0
- **Choose**, which copies a `.gguf` you already have, switches to it, and leaves the other files in place

The runtime library is arm64-v8a. On any other device, Extract still reads the words in the photos and fills the fields from them.

Each file is cached in the app's private storage under its own name. After that, extraction does not use the network. A phone that already saved the Qwen file keeps it and keeps using it until another row is selected. A developer build can drop a catalog file at `app/src/main/assets/models/` using the same file name the list downloads. The app copies it into the cache on the fuel screen. Those assets are not part of this project.

The download links are public Q4_K_M GGUF files. None of them asks for an account:

- `https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf`
- `https://huggingface.co/bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf`
- `https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/resolve/main/SmolLM2-135M-Instruct-Q4_K_M.gguf`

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
