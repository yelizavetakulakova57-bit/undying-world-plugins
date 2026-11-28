package com.undyingworld.undyingfeatures.modules;

public interface FeatureModule {

    void onEnable();

    void onDisable();

    String getModuleName();
}