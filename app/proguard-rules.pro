# Instantiated by name inside the Shizuku (shell uid) process.
-keep class com.usbsmartconnect.app.tethering.TetherUserService { public <init>(...); }
-keep class com.usbsmartconnect.app.tethering.ITetherUserService { *; }
-keep class com.usbsmartconnect.app.tethering.ITetherUserService$* { *; }
