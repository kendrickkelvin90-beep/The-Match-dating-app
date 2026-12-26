# Native Android build validation

The initial CI checks exposed and resolved two foundation-only build setup issues:
- The runner's Android setup action attempted to install the obsolete SDK package named `tools`; the workflow now installs explicit SDK platform/build-tools packages through the runner's SDK manager.
- Kotlin targeted JVM 17 while Android's Java compile defaulted to 1.8; the Android module now sets both Java and Kotlin targets to 17.

These are build configuration fixes only. Runtime integration and device acceptance testing remain outstanding.
