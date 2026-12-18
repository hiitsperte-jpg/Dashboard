package com.matthew.dash;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.location.Location;
import android.location.LocationManager;
import android.media.session.MediaController;
import android.media.MediaMetadata;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_LOC = 41;

    private TextView clock, dateText, wEmoji, wTemp, wDesc, wExtra, wLoc, npTitle, npArtist, batteryText, alarmText;
    private ImageView art;
    private Button btnRefresh, btnPlay, btnPrev, btnNext, btnGrant;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaSessionManager msm;
    private MediaController active;
    private double lat = 51.5072, lon = -0.1276;
    private String locLabel = "London (default)";
    private boolean weatherBusy = false;
    private final Runnable tick = new Runnable() {
        public void run() { updateClock(); handler.postDelayed(this, 1000); }
    };
    private MediaController.Callback cb = new MediaController.Callback() {
        public void onMetadataChanged(MediaMetadata md) { refreshNowPlaying(); }
        public void onPlaybackStateChanged(PlaybackState ps) { updatePlayButton(); }
    };
    private BroadcastReceiver batRx = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) { updateBattery(i); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        clock = (TextView) findViewById(R.id.clock);
        dateText = (TextView) findViewById(R.id.date);
        wEmoji = (TextView) findViewById(R.id.wEmoji);
        wTemp = (TextView) findViewById(R.id.wTemp);
        wDesc = (TextView) findViewById(R.id.wDesc);
        wExtra = (TextView) findViewById(R.id.wExtra);
        wLoc = (TextView) findViewById(R.id.wLoc);
        npTitle = (TextView) findViewById(R.id.npTitle);
        npArtist = (TextView) findViewById(R.id.npArtist);
        batteryText = (TextView) findViewById(R.id.batteryText);
        alarmText = (TextView) findViewById(R.id.alarmText);
        art = (ImageView) findViewById(R.id.art);
        btnRefresh = (Button) findViewById(R.id.btnRefresh);
        btnPlay = (Button) findViewById(R.id.btnPlay);
        btnPrev = (Button) findViewById(R.id.btnPrev);
        btnNext = (Button) findViewById(R.id.btnNext);
        btnGrant = (Button) findViewById(R.id.btnGrant);

        btnRefresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { refreshWeather(); }
        });
        btnGrant.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
            }
        });
        btnPlay.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (active == null) return;
                PlaybackState ps = active.getPlaybackState();
                if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) active.getTransportControls().pause();
                else active.getTransportControls().play(); }
        });
        btnPrev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (active != null) active.getTransportControls().skipToPrevious(); }
        });
        btnNext.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (active != null) active.getTransportControls().skipToNext(); }
        });

        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
        }
        Intent sticky = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        updateBattery(sticky);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(batRx, f);
        refreshNowPlaying();
        try {
            msm = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            msm.addOnActiveSessionsChangedListener(new MediaSessionManager.OnActiveSessionsChangedListener() {
                public void onActiveSessionsChanged(List<android.media.session.MediaController> controllers) {
                    refreshNowPlaying();
                }
            }, new ComponentName(this, MediaListenerService.class));
        } catch (Exception e) { }
        handler.post(tick);
        refreshWeather();
    }

    @Override
    protected void onStop() {
        super.onStop();
        try { unregisterReceiver(batRx); } catch (Exception e) { }
        try {
            if (msm != null) msm.removeOnActiveSessionsChangedListener(null);
        } catch (Exception e) { }
        handler.removeCallbacks(tick);
    }

    private void updateClock() {
        Calendar c = Calendar.getInstance();
        String pattern = DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm";
        SimpleDateFormat tf = new SimpleDateFormat(pattern, Locale.getDefault());
        clock.setText(tf.format(c.getTime()));
        SimpleDateFormat df = new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault());
        dateText.setText(df.format(c.getTime()));
        updateAlarm();
    }

    private void updateAlarm() {
        try {
            String a = Settings.System.getString(getContentResolver(), Settings.System.NEXT_ALARM_FORMATTED);
            if (a == null || a.length() == 0) { alarmText.setText(""); }
            else { alarmText.setText("\u23F0 Next alarm: " + a); }
        } catch (Exception e) { }
    }

    private void updateBattery(Intent i) {
        if (i == null) return;
        int level = i.getIntExtra("level", -1);
        int scale = i.getIntExtra("scale", 100);
        int status = i.getIntExtra("status", -1);
        if (level < 0) return;
        int pct = Math.round(level * 100f / scale);
        boolean charging = status == 2 || status == 5;
        batteryText.setText((charging ? "\u26A1 " : "\uD83D\uDD0B ") + pct + "%" + (charging ? " charging" : ""));
    }

    private boolean listenerGranted() {
        try {
            String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return s != null && s.contains(getPackageName());
        } catch (Exception e) { return false; }
    }

    private void refreshNowPlaying() {
        if (!listenerGranted()) {
            btnGrant.setVisibility(View.VISIBLE);
            npTitle.setText("Now playing needs access");
            npArtist.setText("Tap below to allow it");
            art.setImageResource(0);
            btnPlay.setEnabled(false); btnPrev.setEnabled(false); btnNext.setEnabled(false);
            return;
        }
        btnGrant.setVisibility(View.GONE);
        try {
            if (msm == null) msm = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<android.media.session.MediaController> list =
                msm.getActiveSessions(new ComponentName(this, MediaListenerService.class));
            MediaController best = null;
            for (int i = 0; i < list.size(); i++) {
                MediaController c = list.get(i);
                PlaybackState ps = c.getPlaybackState();
                if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) { best = c; break; }
                if (best == null) best = c;
            }
            setController(best);
        } catch (SecurityException e) {
            btnGrant.setVisibility(View.VISIBLE);
            npTitle.setText("Now playing needs access");
            npArtist.setText("Tap below to allow it");
        } catch (Exception e) {
            setController(null);
        }
    }

    private void setController(MediaController c) {
        if (active != null) { try { active.unregisterCallback(cb); } catch (Exception e) { } }
        active = c;
        boolean has = c != null && c.getMetadata() != null;
        btnPlay.setEnabled(c != null);
        btnPrev.setEnabled(c != null);
        btnNext.setEnabled(c != null);
        if (!has) {
            npTitle.setText("Nothing playing");
            npArtist.setText("");
            art.setImageResource(0);
            btnPlay.setText("\u25B6");
            return;
        }
        c.registerCallback(cb, handler);
        MediaMetadata md = c.getMetadata();
        String t = md.getString(MediaMetadata.METADATA_KEY_TITLE);
        String a = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        npTitle.setText(t == null ? "Unknown title" : t);
        npArtist.setText(a == null || a.length() == 0 ? "" : a);
        Bitmap bm = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (bm == null) {
            String uri = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
            if (uri != null) {
                try {
                    InputStream in = getContentResolver().openInputStream(android.net.Uri.parse(uri));
                    if (in != null) bm = BitmapFactory.decodeStream(in);
                } catch (Exception e) { }
            }
        }
        if (bm != null) art.setImageBitmap(bm); else art.setImageResource(0);
        updatePlayButton();
    }

    private void updatePlayButton() {
        boolean playing = false;
        if (active != null && active.getPlaybackState() != null
                && active.getPlaybackState().getState() == PlaybackState.STATE_PLAYING) playing = true;
        btnPlay.setText(playing ? "\u23F8" : "\u25B6");
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == REQ_LOC) refreshWeather();
    }

    private void readLastLocation() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            Location best = null;
            String[] provs = { LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER };
            for (String p : provs) {
                try {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (Exception e) { }
            }
            if (best != null) {
                lat = best.getLatitude(); lon = best.getLongitude();
                locLabel = "Near you";
            } else {
                lat = 51.5072; lon = -0.1276; locLabel = "London (default)";
            }
        } catch (Exception e) {
            lat = 51.5072; lon = -0.1276; locLabel = "London (default)";
        }
    }

    private void refreshWeather() {
        if (weatherBusy) return;
        weatherBusy = true;
        readLastLocation();
        wDesc.setText("Loading\u2026");
        new Thread(new Runnable() {
            public void run() {
                try {
                    String u = "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                        + "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m,relative_humidity_2m"
                        + "&daily=temperature_2m_max,temperature_2m_min&forecast_days=1&timezone=auto";
                    HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                    conn.setConnectTimeout(8000); conn.setReadTimeout(8000);
                    conn.setRequestProperty("User-Agent", "Dashboard/1.0");
                    InputStream in = conn.getInputStream();
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096]; int n;
                    while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                    in.close();
                    JSONObject o = new JSONObject(bos.toString("UTF-8"));
                    JSONObject cur = o.getJSONObject("current");
                    JSONObject day = o.getJSONObject("daily");
                    final double temp = cur.getDouble("temperature_2m");
                    final double feels = cur.getDouble("apparent_temperature");
                    final int code = cur.getInt("weather_code");
                    final double wind = cur.getDouble("wind_speed_10m");
                    final int hum = cur.getInt("relative_humidity_2m");
                    final double tmax = day.getJSONArray("temperature_2m_max").getDouble(0);
                    final double tmin = day.getJSONArray("temperature_2m_min").getDouble(0);
                    handler.post(new Runnable() {
                        public void run() {
                            weatherBusy = false;
                            wEmoji.setText(weatherEmojiStr(code));
                            wTemp.setText(String.format(Locale.US, "%.0f\u00B0", temp));
                            wDesc.setText(weatherDesc(code) + " \u00b7 feels " + String.format(Locale.US, "%.0f\u00B0", feels));
                            wExtra.setText("H " + String.format(Locale.US, "%.0f\u00B0", tmax)
                                + "  L " + String.format(Locale.US, "%.0f\u00B0", tmin)
                                + String.format(Locale.US, "  \u00b7  wind %.0f km/h  \u00b7  %d%%", wind, hum));
                            wLoc.setText(locLabel);
                        }
                    });
                } catch (final Exception e) {
                    handler.post(new Runnable() {
                        public void run() {
                            weatherBusy = false;
                            wDesc.setText("Couldn't load weather");
                            wExtra.setText("");
                            wLoc.setText(locLabel);
                        }
                    });
                }
            }
        }).start();
    }

    private String weatherEmojiStr(int code) {
        if (code == 0) return "\u2600\uFE0F";
        if (code <= 2) return "\uD83C\uDF24\uFE0F";
        if (code == 3) return "\u2601\uFE0F";
        if (code == 45 || code == 48) return "\uD83C\uDF2B\uFE0F";
        if (code >= 51 && code <= 57) return "\uD83C\uDF26\uFE0F";
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return "\uD83C\uDF27\uFE0F";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "\uD83C\uDF28\uFE0F";
        if (code >= 95) return "\u26C8\uFE0F";
        return "\uD83C\uDF24\uFE0F";
    }

    private String weatherDesc(int code) {
        if (code == 0) return "Clear sky";
        if (code == 1) return "Mainly clear";
        if (code == 2) return "Partly cloudy";
        if (code == 3) return "Overcast";
        if (code == 45 || code == 48) return "Fog";
        if (code == 51) return "Light drizzle";
        if (code == 53 || code == 55) return "Drizzle";
        if (code == 56 || code == 57) return "Freezing drizzle";
        if (code == 61 || code == 80) return "Light rain";
        if (code == 63 || code == 81) return "Rain";
        if (code == 65 || code == 82) return "Heavy rain";
        if (code == 66 || code == 67) return "Freezing rain";
        if (code == 71 || code == 85) return "Light snow";
        if (code == 73) return "Snow";
        if (code == 75 || code == 86) return "Heavy snow";
        if (code == 77) return "Snow grains";
        if (code == 95) return "Thunderstorm";
        if (code == 96 || code == 99) return "Thunderstorm, hail";
        return "Weather";
    }
}
