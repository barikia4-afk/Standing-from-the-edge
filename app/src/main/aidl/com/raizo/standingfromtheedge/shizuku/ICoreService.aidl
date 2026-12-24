package com.raizo.standingfromtheedge.shizuku;

/**
 * Generic privileged interface exposed by CoreUserService while bound through
 * Shizuku. No target package, signature or Shizuku version is encoded here.
 */
interface ICoreService {
    int getPid();
    boolean injectMouse(int action, float x, float y, int buttons);
    boolean injectKey(int keyCode);
    boolean clickAt(float x, float y);
    boolean injectScroll(float x, float y, float deltaY);
    boolean runShell(String command);
    boolean takeScreenshot();
}
