package com.ishdemon.ownconfig;

import android.app.Application;

/** Application entry point that initializes the standalone config client. */
public final class OwnConfigApplication extends Application {
  private OwnConfig ownConfig;

  @Override
  public void onCreate() {
    super.onCreate();
    ownConfig = OwnConfig.getInstance(
        this,
        BuildConfig.OWN_CONFIG_FETCH_ENDPOINT,
        BuildConfig.OWN_CONFIG_ENCRYPTION_KEY);
  }

  public OwnConfig getOwnConfig() {
    return ownConfig;
  }
}
