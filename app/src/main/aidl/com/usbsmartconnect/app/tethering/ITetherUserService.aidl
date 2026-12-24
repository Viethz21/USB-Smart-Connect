package com.usbsmartconnect.app.tethering;

interface ITetherUserService {
    // Transaction code reserved by Shizuku for shutting the process down.
    void destroy() = 16777114;

    // function: 0 = charging only, 1 = RNDIS, 2 = NCM. Returns null on success, otherwise the error.
    String setUsbFunction(int function) = 1;
}
