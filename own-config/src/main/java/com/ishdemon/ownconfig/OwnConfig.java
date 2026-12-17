package com.ishdemon.ownconfig;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.util.AtomicFile;

import androidx.annotation.NonNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;
import org.json.JSONArray;
import org.json.JSONObject;

/** Standalone client for a Remote Config compatible JSON fetch endpoint. */
public final class OwnConfig {
  private static final String PREFS = "own_remote_config";
  private static final String LAST_FETCH = "last_fetch";
  private static final String BACKOFF_END = "backoff_end";
  private static final String FAILED_FETCHES = "failed_fetches";
  private static final String UNAVAILABLE_FETCHES = "unavailable_fetches";
  private static final long[] BACKOFF_MINUTES = {2, 4, 8, 16, 32, 64, 128, 256};
  private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
  private static volatile OwnConfig instance;

  private final Context context;
  private final SharedPreferences prefs;
  private final String appId;
  private final String fetchEndpoint;
  private final String encryptionKey;
  private final AtomicFile fetchedConfigFile;
  private final AtomicFile activatedConfigFile;
  private final AtomicFile defaultsConfigFile;
  private volatile String fetchedResponse;
  private volatile String activatedResponse;
  private volatile String fetchedConfigJson;
  private volatile String activatedConfigJson;
  private volatile Map<String, String> activeValues = Collections.emptyMap();
  private volatile Map<String, String> defaultValues = Collections.emptyMap();
  private volatile OwnConfigSettings settings = new OwnConfigSettings.Builder().build();

  private OwnConfig(Context context, String endpoint, String encryptionKey) {
    this.context = context.getApplicationContext();
    this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    this.appId = resolveAppId(this.context);
    this.fetchEndpoint = endpoint;
    this.encryptionKey = encryptionKey;
    String storageKey = Integer.toHexString(appId.hashCode());
    this.fetchedConfigFile = new AtomicFile(new File(this.context.getFilesDir(), "own_config_" + storageKey + "_fetched.txt"));
    this.activatedConfigFile = new AtomicFile(new File(this.context.getFilesDir(), "own_config_" + storageKey + "_activated.txt"));
    this.defaultsConfigFile = new AtomicFile(new File(this.context.getFilesDir(), "own_config_" + storageKey + "_defaults.json"));
    this.fetchedResponse = readConfig(fetchedConfigFile);
    this.activatedResponse = readConfig(activatedConfigFile);
    this.fetchedConfigJson = decodeEncryptedResponse(fetchedResponse, encryptionKey);
    this.activatedConfigJson = decodeEncryptedResponse(activatedResponse, encryptionKey);
    this.activeValues = parseConfig(activatedConfigJson);
    this.defaultValues = parseConfig(readConfig(defaultsConfigFile));
  }

  /** Creates or returns the process-wide client using the host app's complete endpoint URL. */
  public static OwnConfig getInstance(Context context, String endpoint, String encryptionKey) {
    if (endpoint == null || endpoint.isEmpty()) throw new IllegalArgumentException("Endpoint is required");
    if (instance == null) {
      synchronized (OwnConfig.class) {
        if (instance == null) instance = new OwnConfig(context, endpoint, encryptionKey);
      }
    }
    return instance;
  }

  /** Creates an isolated client using the supplied complete endpoint URL. */
  public static OwnConfig create(Context context, String endpoint, String encryptionKey) {
    if (endpoint == null || endpoint.isEmpty()) throw new IllegalArgumentException("Endpoint is required");
    return new OwnConfig(context, endpoint, encryptionKey);
  }

  /** Returns app ID from the Google Services generated resource or packaged JSON, if available. */
  private static String resolveAppId(Context context) {
    int resourceId = context.getResources().getIdentifier("google_app_id", "string", context.getPackageName());
    if (resourceId != 0) {
      String generatedAppId = context.getString(resourceId);
      if (!generatedAppId.isEmpty()) return generatedAppId;
    }

    try (InputStream stream = context.getAssets().open("google-services.json");
         ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      byte[] buffer = new byte[4096];
      int count;
      while ((count = stream.read(buffer)) != -1) output.write(buffer, 0, count);
      JSONObject root = new JSONObject(output.toString(StandardCharsets.UTF_8.name()));
      JSONArray clients = root.optJSONArray("client");
      if (clients != null) {
        String packageName = context.getPackageName();
        for (int i = 0; i < clients.length(); i++) {
          JSONObject client = clients.optJSONObject(i);
          JSONObject clientInfo = client == null ? null : client.optJSONObject("client_info");
          JSONObject androidInfo = clientInfo == null ? null : clientInfo.optJSONObject("android_client_info");
          if (androidInfo != null && packageName.equals(androidInfo.optString("package_name"))) {
            String jsonAppId = clientInfo.optString("mobilesdk_app_id");
            if (!jsonAppId.isEmpty()) return jsonAppId;
          }
        }
      }
    } catch (IOException | JSONException ignored) {
      // The standard Google Services plugin usually exposes this value as a generated resource.
    }

    // Keep non-Firebase backends usable when no Google Services config is present.
    return context.getPackageName();
  }

  public CompletableFuture<Void> fetch() { return fetch(settings.getMinimumFetchIntervalInSeconds()); }

  public CompletableFuture<Void> fetch(long minimumFetchIntervalSeconds) {
    return CompletableFuture.runAsync(() -> performFetch(minimumFetchIntervalSeconds), EXECUTOR);
  }

  public CompletableFuture<Boolean> fetchAndActivate() {
    return fetch().thenCompose(ignored -> activate());
  }

  public CompletableFuture<Boolean> activate() {
    return CompletableFuture.supplyAsync(() -> {
      String fetched = fetchedConfigJson;
      String encryptedFetched = fetchedResponse;
      if (fetched == null || encryptedFetched == null || encryptedFetched.equals(activatedResponse)) return false;
      try {
        writeConfig(activatedConfigFile, encryptedFetched);
        activatedResponse = encryptedFetched;
        activatedConfigJson = fetched;
        activeValues = parseConfig(fetched);
        return true;
      } catch (IOException e) {
        throw new IllegalStateException("Unable to activate fetched config", e);
      }
    }, EXECUTOR);
  }

  public String getString(String key) { return getValueString(key, ""); }
  public boolean getBoolean(String key) {
    String value = getValueString(key, "").trim().toLowerCase(Locale.ROOT);
    if (value.equals("1") || value.equals("true") || value.equals("t") || value.equals("yes") || value.equals("y") || value.equals("on")) return true;
    if (value.isEmpty() || value.equals("0") || value.equals("false") || value.equals("f") || value.equals("no") || value.equals("n") || value.equals("off")) return false;
    return false;
  }
  public long getLong(String key) { try { return Long.parseLong(getString(key).trim()); } catch (RuntimeException e) { return 0L; } }
  public double getDouble(String key) { try { return Double.parseDouble(getString(key).trim()); } catch (RuntimeException e) { return 0d; } }

  public CompletableFuture<Void> setDefaultsAsync(Map<String, ?> defaults) {
    return CompletableFuture.runAsync(() -> {
      String json = new JSONObject(defaults).toString();
      try {
        writeConfig(defaultsConfigFile, json);
        defaultValues = parseConfig(json);
      } catch (IOException e) {
        throw new IllegalStateException("Unable to save default config", e);
      }
    }, EXECUTOR);
  }

  public CompletableFuture<Void> setConfigSettingsAsync(OwnConfigSettings settings) {
    this.settings = settings;
    return CompletableFuture.completedFuture(null);
  }

  public CompletableFuture<Void> reset() {
    return CompletableFuture.runAsync(() -> {
      synchronized (fetchedConfigFile) { fetchedConfigFile.delete(); }
      synchronized (activatedConfigFile) { activatedConfigFile.delete(); }
      synchronized (defaultsConfigFile) { defaultsConfigFile.delete(); }
      fetchedConfigJson = null;
      fetchedResponse = null;
      activatedResponse = null;
      activatedConfigJson = null;
      activeValues = Collections.emptyMap();
      defaultValues = Collections.emptyMap();
      prefs.edit().remove(LAST_FETCH).remove(BACKOFF_END).remove(FAILED_FETCHES)
          .remove(UNAVAILABLE_FETCHES).remove("etag").apply();
    }, EXECUTOR);
  }

  public Map<String, String> getAll() {
    Map<String, String> result = new HashMap<>();
    result.putAll(activeValues);
    defaultValues.forEach(result::putIfAbsent);
    return Collections.unmodifiableMap(result);
  }

  private String readConfig(AtomicFile file) {
    synchronized (file) {
      try (FileInputStream input = file.openRead(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
        byte[] buffer = new byte[4096];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return new String(output.toByteArray(), StandardCharsets.UTF_8);
      } catch (IOException ignored) {
        return null;
      }
    }
  }

  private void writeConfig(AtomicFile file, String json) throws IOException {
    synchronized (file) {
      FileOutputStream output = file.startWrite();
      try {
        output.write(json.getBytes(StandardCharsets.UTF_8));
        file.finishWrite(output);
      } catch (IOException e) {
        file.failWrite(output);
        throw e;
      }
    }
  }

  private static Map<String, String> parseConfig(String json) {
    if (json == null) return Collections.emptyMap();
    Map<String, String> values = new HashMap<>();
    try {
      JSONObject object = new JSONObject(json);
      Iterator<String> keys = object.keys();
      while (keys.hasNext()) {
        String key = keys.next();
        Object value = object.opt(key);
        if (value != null && value != JSONObject.NULL) values.put(key, String.valueOf(value));
      }
    } catch (JSONException ignored) {
      return Collections.emptyMap();
    }
    return Collections.unmodifiableMap(values);
  }

  private String getValueString(String key, String fallback) {
    Map<String, String> values = getAll();
    String value = values.get(key);
    return value == null ? fallback : value;
  }

  private synchronized void performFetch(long minInterval) {
    int keyLength = encryptionKey == null ? 0 : encryptionKey.getBytes(StandardCharsets.UTF_8).length;
    if (keyLength != 16 && keyLength != 24 && keyLength != 32) {
      throw new IllegalStateException("Configure an AES key of 16, 24, or 32 UTF-8 bytes using ownConfigEncryptionKey");
    }
    long now = System.currentTimeMillis();
    long backoffEnd = prefs.getLong(BACKOFF_END, 0L);
    if (now < backoffEnd) throw new OwnConfigFetchThrottledException(backoffEnd);
    if (now - prefs.getLong(LAST_FETCH, 0L) < minInterval * 1000L) return;
    HttpURLConnection connection = null;
    try {
      URL url = new URL(fetchEndpoint);
      connection = (HttpURLConnection) url.openConnection();
      connection.setRequestMethod("POST");
      connection.setConnectTimeout((int) Math.min(Integer.MAX_VALUE, settings.getFetchTimeoutInSeconds() * 1000));
      connection.setReadTimeout((int) Math.min(Integer.MAX_VALUE, settings.getFetchTimeoutInSeconds() * 1000));
      connection.setRequestProperty("Content-Type", "application/json");
      connection.setRequestProperty("Accept", "text/plain");
      connection.setRequestProperty("x-client", "android");
      connection.setRequestProperty("platform", "android");
      setAppVersionHeaders(connection);
      String oldEtag = prefs.getString("etag", null);
      if (oldEtag != null) connection.setRequestProperty("If-None-Match", oldEtag);
      int status = connection.getResponseCode();
      if (status == HttpURLConnection.HTTP_NOT_MODIFIED) {
        clearBackoff();
        prefs.edit().putLong(LAST_FETCH, now).apply();
        return;
      }
      if (status == 429) {
        throw throttle(now);
      }
      if (status == HttpURLConnection.HTTP_UNAVAILABLE) {
        int unavailableCount = prefs.getInt(UNAVAILABLE_FETCHES, 0) + 1;
        prefs.edit().putInt(UNAVAILABLE_FETCHES, unavailableCount).apply();
        if (unavailableCount >= 2) throw throttle(now);
        throw new IllegalStateException("Fetch failed with HTTP " + status + " (server unavailable)");
      }
      String encryptedResponse = readEncryptedResponse(status, connection);
      String fetchedJson = decodeEncryptedResponse(encryptedResponse, encryptionKey);
      clearBackoff();
      writeConfig(fetchedConfigFile, encryptedResponse);
      fetchedResponse = encryptedResponse;
      fetchedConfigJson = fetchedJson;
      prefs.edit().putString("etag", connection.getHeaderField("ETag")).putLong(LAST_FETCH, now).apply();
    } catch (OwnConfigFetchThrottledException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException("Unable to fetch remote config", e);
    } finally {
      if (connection != null) connection.disconnect();
    }
  }

  @NonNull
  private static String readEncryptedResponse(int status, HttpURLConnection connection) throws IOException {
    if (status < 200 || status >= 300) throw new IllegalStateException("Fetch failed with HTTP " + status);
    try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      byte[] buffer = new byte[4096];
      int count;
      while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
      return output.toString(StandardCharsets.UTF_8.name());
    }
  }

  private static String decodeEncryptedResponse(String encryptedResponse, String encryptionKey) {
    if (encryptedResponse == null) return null;
    try {
      String decryptedBody = UtilsKt.decrypt(encryptionKey, encryptedResponse.trim());
      JSONObject response = new JSONObject(decryptedBody);
      JSONObject entries = response.optJSONObject("entries");
      return entries == null ? response.toString() : entries.toString();
    } catch (Exception e) {
      throw new IllegalStateException("Unable to decrypt stored config response", e);
    }
  }

  private OwnConfigFetchThrottledException throttle(long now) {
    int failedFetches = prefs.getInt(FAILED_FETCHES, 0);
    long delayMinutes = BACKOFF_MINUTES[Math.min(failedFetches, BACKOFF_MINUTES.length - 1)];
    long endTime = now + delayMinutes * 60_000L;
    prefs.edit().putInt(FAILED_FETCHES, failedFetches + 1).putLong(BACKOFF_END, endTime).apply();
    return new OwnConfigFetchThrottledException(endTime);
  }

  private void clearBackoff() {
    prefs.edit().remove(BACKOFF_END).remove(FAILED_FETCHES).remove(UNAVAILABLE_FETCHES).apply();
  }

  private void setAppVersionHeaders(HttpURLConnection connection) {
    String appVersion = "";
    String appBuild = "";
    try {
      PackageInfo packageInfo = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
      appVersion = packageInfo.versionName == null ? "" : packageInfo.versionName;
      appBuild = Long.toString(Build.VERSION.SDK_INT >= 28
          ? packageInfo.getLongVersionCode() : packageInfo.versionCode);
    } catch (PackageManager.NameNotFoundException ignored) { }
    connection.setRequestProperty("X-App-Version", appVersion);
    connection.setRequestProperty("x-build-number", appBuild);
  }

}
