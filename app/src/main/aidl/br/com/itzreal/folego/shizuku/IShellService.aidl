package br.com.itzreal.folego.shizuku;

interface IShellService {
    void destroy() = 16777115;

    boolean trimCaches();
    boolean forceStopPackage(String packageName);
    int forceStopPackagesCsv(String packagesCsv);
    String getRunningUserPackages();
    boolean setAnimationScale(float scale);
    float getAnimationScale();
    boolean setLowPowerMode(boolean enabled);
    boolean isLowPowerMode();
    String runBgDexopt();
    String getThermalSummary();
    boolean setScreenBrightness(int value0to255);
}
