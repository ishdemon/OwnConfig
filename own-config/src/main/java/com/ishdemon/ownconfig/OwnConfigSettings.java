package com.ishdemon.ownconfig;

/** Fetch behavior settings. */
public final class OwnConfigSettings {
  private final long fetchTimeoutSeconds;
  private final long minimumFetchIntervalSeconds;

  private OwnConfigSettings(Builder builder) {
    fetchTimeoutSeconds = builder.fetchTimeoutSeconds;
    minimumFetchIntervalSeconds = builder.minimumFetchIntervalSeconds;
  }

  public long getFetchTimeoutInSeconds() { return fetchTimeoutSeconds; }
  public long getMinimumFetchIntervalInSeconds() { return minimumFetchIntervalSeconds; }

  public static final class Builder {
    private long fetchTimeoutSeconds = 60;
    private long minimumFetchIntervalSeconds = 12 * 60 * 60;

    public Builder setFetchTimeoutInSeconds(long seconds) {
      if (seconds < 0) throw new IllegalArgumentException("Timeout must be non-negative");
      fetchTimeoutSeconds = seconds;
      return this;
    }

    public Builder setMinimumFetchIntervalInSeconds(long seconds) {
      if (seconds < 0) throw new IllegalArgumentException("Fetch interval must be non-negative");
      minimumFetchIntervalSeconds = seconds;
      return this;
    }

    public OwnConfigSettings build() { return new OwnConfigSettings(this); }
  }
}
