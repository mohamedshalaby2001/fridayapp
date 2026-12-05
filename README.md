# Friday POS — Android V1 source

Arabic-first Android point-of-sale starter project for the Friday business.

## Included
- Kotlin + Jetpack Compose UI
- Local Room database for products, invoices and invoice lines
- Product entry with selling price and stock quantity
- Invoice creation and stock deduction
- Invoice history
- Bluetooth paired-device picker
- Initial Bluetooth Classic RFCOMM / ESC-POS raster print transport scaffold

## Important printer integration status
The supplied label identifies the printer as Honeywell LNX3-0. Honeywell's public LNX3 datasheet confirms Bluetooth 5.0 + BLE, 203 dpi, media width 43–80 mm, Android SDK availability, and multiple printer languages including ESC/P, CPCL and ESC/POS. However, the exact Android transport/profile and command configuration for this particular printer have not yet been validated against the physical unit. The current code contains an RFCOMM/SPP prototype only; do not treat it as confirmed working with LNX3 until tested. If the unit is BLE-only for the selected configuration, the transport must be replaced with the documented Honeywell SDK/API or the supported BLE service.

## Build
1. Open this folder in Android Studio (latest stable).
2. Allow Gradle sync.
3. Connect an Android phone and run the `app` configuration.
4. Pair the LNX3 from Android Bluetooth settings, then open printer settings in Friday.
5. Test print and verify paper width / Arabic output before production use.

## Current limitations
- This is a source-code starter, not a signed APK.
- No successful Android build or physical printer test has been performed in this environment.
- Invoice detail view, invoice reprint from history, editing/deleting products, stock adjustments, backup/export, and final LNX3 BLE/SDK integration remain to be completed.
- Invoice save currently uses local database operations; production hardening should wrap invoice + stock deduction in a Room transaction and reject any stock deduction failure.


## V1 follow-up changes
- Invoice details dialog with customer, phone, line items, total, and reprint button.
- Invoice + stock deductions now use a Room @Transaction helper and validate quantities before writing.
- Reprint currently calls the prototype Bluetooth Classic transport and still requires a real Honeywell LNX3-0 test.
