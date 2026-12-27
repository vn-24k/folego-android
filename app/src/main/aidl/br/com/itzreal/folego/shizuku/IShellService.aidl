package br.com.itzreal.folego.shizuku;

interface IShellService {
    void destroy() = 16777115;

    boolean trimCaches();
    boolean forceStopPackage(String packageName);
    int forceStopPackagesCsv(String packagesCsv);
    String getRunningUserPackages();
    String getProcessMetricsCsv();
    boolean setAnimationScale(float scale);
    float getAnimationScale();
    boolean setLowPowerMode(boolean enabled);
    boolean isLowPowerMode();
    String runBgDexopt();
    boolean compilePackageSpeedProfile(String packageName);
    boolean compilePackageSpeed(String packageName);
    String getThermalSummary();
    String getMemoryPressureRaw();
    String getWakelocksSummary();
    boolean setScreenBrightness(int value0to255);
    int getScreenBrightness();
    int getScreenBrightnessMode();
    boolean restoreScreenBrightness(int mode, int value0to255);
    boolean setPeakRefreshRate(float hz);
    float getPeakRefreshRate();
    boolean setStandbyBucket(String packageName, String bucket);
    String getStandbyBucket(String packageName);
    boolean setRunAnyInBackground(String packageName, String mode);
    String getRunAnyInBackground(String packageName);
    boolean setPackageSuspended(String packageName, boolean suspended);
    String getSuspendedPackages();
}
