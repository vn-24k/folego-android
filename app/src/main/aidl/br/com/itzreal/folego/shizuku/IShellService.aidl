package br.com.itzreal.folego.shizuku;

interface IShellService {
    void destroy() = 16777114;

    boolean trimCaches() = 1;
    boolean forceStopPackage(String packageName) = 2;
    int forceStopPackagesCsv(String packagesCsv) = 3;
    String getRunningUserPackages() = 4;
    String getProcessMetricsCsv() = 5;
    boolean setAnimationScale(float scale) = 6;
    float getAnimationScale() = 7;
    boolean setLowPowerMode(boolean enabled) = 8;
    boolean isLowPowerMode() = 9;
    String runBgDexopt() = 10;
    boolean compilePackageSpeedProfile(String packageName) = 11;
    boolean compilePackageSpeed(String packageName) = 12;
    String getThermalSummary() = 13;
    String getMemoryPressureRaw() = 14;
    String getWakelocksSummary() = 15;
    boolean setScreenBrightness(int value0to255) = 16;
    int getScreenBrightness() = 17;
    int getScreenBrightnessMode() = 18;
    boolean restoreScreenBrightness(int mode, int value0to255) = 19;
    boolean setPeakRefreshRate(float hz) = 20;
    float getPeakRefreshRate() = 21;
    boolean setStandbyBucket(String packageName, String bucket) = 22;
    String getStandbyBucket(String packageName) = 23;
    boolean setRunAnyInBackground(String packageName, String mode) = 24;
    String getRunAnyInBackground(String packageName) = 25;
    boolean setPackageSuspended(String packageName, boolean suspended) = 26;
    String getSuspendedPackages() = 27;
    String getTermuxProcessSummary() = 28;
    String getBatteryUseSummary() = 29;
}
