package com.ishdemon.ownconfig;

/** Thrown when a fetch is attempted before the client-side backoff period expires. */
public final class OwnConfigFetchThrottledException extends RuntimeException {
  private final long throttleEndTimeMillis;

  public OwnConfigFetchThrottledException(long throttleEndTimeMillis) {
    super("Fetch is throttled until " + throttleEndTimeMillis + " (epoch milliseconds)");
    this.throttleEndTimeMillis = throttleEndTimeMillis;
  }

  /** Returns the earliest time a fetch may be attempted again, in epoch milliseconds. */
  public long getThrottleEndTimeMillis() {
    return throttleEndTimeMillis;
  }
}
