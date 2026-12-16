package com.alexis.btfar;

// Implemented by HeadsetControlService, which Shizuku runs in a shell-privileged process.
interface IHeadsetControl {
    // Reserved transaction id required by Shizuku's UserService contract
    void destroy() = 16777114;

    // Both return a short human-readable result ("OK" or the reason of the failure)
    String disconnect(String mac) = 1;
    String connect(String mac) = 2;
}
