package com.amazon.tv.tvrecommendations.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build.VERSION;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserHandle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.Log;

import com.amazon.tv.tvrecommendations.service.RecommendationsManager.NotificationResolver;

import java.util.LinkedHashMap;
import java.util.Map;

public abstract class BaseNotificationsService extends NotificationListenerService implements NotificationResolver {
    private ConnectivityManager mConnectivityManager;
    private UserHandle mCurrentUser;
    private RecommendationsManager mManager;
    private final RankerParametersFactory mRankerParametersFactory;
    private BroadcastReceiver mReceiver;
    private final String mTag;
    private final boolean mUnbundled;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, StatusBarNotification> mPendingNotifications = new LinkedHashMap<>();
    private HandlerThread mFetchThread;
    private Handler mFetchHandler;
    private boolean mListenerConnected;
    private boolean mFetchingNotifications;
    private int mFetchGeneration;
    private volatile boolean mDestroyed;

    public BaseNotificationsService(boolean unbundled, RankerParametersFactory rankerParametersFactory) {
        this.mUnbundled = unbundled;
        this.mRankerParametersFactory = rankerParametersFactory;
        this.mTag = unbundled ? "UB-BaseNotifService" : "B-BaseNotifService";
    }

    public void onCreate() {
        super.onCreate();
        mFetchThread = new HandlerThread("RecommendationSnapshot");
        mFetchThread.start();
        mFetchHandler = new Handler(mFetchThread.getLooper());
        // UserManager manager = (UserManager) getApplicationContext().getSystemService(Context.USER_SERVICE);
        // this.mCurrentUser = manager.getUserProfiles().get(0); // todo hacky
        Context appContext = getApplicationContext();
        this.mConnectivityManager = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
        IntentFilter filter = new IntentFilter();
        filter.addAction("android.net.conn.CONNECTIVITY_CHANGE");
        this.mManager = RecommendationsManager.getInstance(this, this.mUnbundled, this.mRankerParametersFactory);
        this.mReceiver = new BroadcastReceiver() {
            public void onReceive(Context context, Intent intent) {
                NetworkInfo info = BaseNotificationsService.this.mConnectivityManager.getActiveNetworkInfo();
                if (info == null || !info.isConnected()) {
                    BaseNotificationsService.this.mManager.removeAllCaptivePortalNotifications();
                }
            }
        };
        appContext.registerReceiver(this.mReceiver, filter);
        this.mManager.setNotificationResolver(this);
        this.mManager.onCreate();
    }

    public void onDestroy() {
        mDestroyed = true;
        invalidateNotificationFetch();
        mMainHandler.removeCallbacksAndMessages(null);
        mFetchHandler.removeCallbacksAndMessages(null);
        mFetchThread.quitSafely();
        getApplicationContext().unregisterReceiver(this.mReceiver);
        this.mManager.onDestroy();
        super.onDestroy();
    }

    public void cancelRecommendation(String key) {
        super.cancelNotification(key);
    }

    public StatusBarNotification getNotification(String key) {
        if (TextUtils.isEmpty(key)) {
            return null;
        }
        String[] keySet = new String[]{key};
        StatusBarNotification[] ret = null;
        if (this.mManager.isConnectedToNotificationService()) {
            try {
                ret = getActiveNotifications(keySet);
                if (ret != null) for (StatusBarNotification item : ret) {
                    RecommendationsUtil.restoreLargeIcon(this, item.getNotification());
                }
            } catch (SecurityException e) {
                Log.d(this.mTag, "Exception fetching notification", e);
            }
        } else {
            Log.e(this.mTag, "Image request with DISCONNECTED service, ignoring request.");
        }
        if (ret == null || ret.length <= 0) {
            return null;
        }
        return ret[0];
    }

    public void fetchExistingNotifications() {
        // Client registration can request another snapshot while the first one is still loading.
        if (mDestroyed || !mListenerConnected || mFetchingNotifications) {
            return;
        }
        mFetchingNotifications = true;
        mPendingNotifications.clear();
        final int generation = ++mFetchGeneration;
        mFetchHandler.post(() -> {
            long startedAt = SystemClock.elapsedRealtime();
            StatusBarNotification[] snapshot;
            try {
                // Android 7 unpacks notification bitmaps inside this call.
                snapshot = getActiveNotifications();
                if (snapshot != null) {
                    for (StatusBarNotification item : snapshot) {
                        if (RecommendationsUtil.isRecommendation(item)) {
                            RecommendationsUtil.restoreLargeIcon(this, item.getNotification());
                        }
                    }
                }
            } catch (RuntimeException error) {
                Log.w(mTag, "Unable to read recommendation snapshot", error);
                mMainHandler.post(() -> finishNotificationFetch(generation, null));
                return;
            }
            if (mDestroyed) {
                return;
            }
            Log.i(mTag, "Recommendation snapshot loaded on worker in "
                    + (SystemClock.elapsedRealtime() - startedAt) + " ms");
            final StatusBarNotification[] notifications = snapshot;
            mMainHandler.post(() -> finishNotificationFetch(generation, notifications));
        });
    }

    private void finishNotificationFetch(int generation, StatusBarNotification[] notifications) {
        if (mDestroyed || !mListenerConnected || generation != mFetchGeneration) {
            return;
        }
        mFetchingNotifications = false;
        if (notifications == null) {
            mPendingNotifications.clear();
            return;
        }

        Map<String, StatusBarNotification> current = new LinkedHashMap<>();
        for (StatusBarNotification notification : notifications) {
            if (notification != null) {
                current.put(notification.getKey(), notification);
            }
        }
        // Keep posts, updates and removals received after the snapshot request began.
        for (Map.Entry<String, StatusBarNotification> change : mPendingNotifications.entrySet()) {
            if (change.getValue() == null) {
                current.remove(change.getKey());
            } else {
                current.put(change.getKey(), change.getValue());
            }
        }
        mPendingNotifications.clear();
        onFetchExistingNotifications(current.values().toArray(new StatusBarNotification[0]));
    }

    private void invalidateNotificationFetch() {
        mListenerConnected = false;
        mFetchingNotifications = false;
        mFetchGeneration++;
        mPendingNotifications.clear();
    }

    protected void onFetchExistingNotifications(StatusBarNotification[] notifications) {
        // if (BuildConfig.DEBUG) Log.d(this.mTag, " onFetchExistingNotifications +++ resetNotifications +++");
        this.mManager.resetNotifications();
        int categories = 0;
        int legacyArtwork = 0;
        int modernArtwork = 0;
        for (StatusBarNotification sbn : notifications) {
            if (RecommendationsUtil.isRecommendation(sbn)) {
                categories++;
                if (sbn.getNotification().largeIcon != null) legacyArtwork++;
                if (VERSION.SDK_INT >= 23 && sbn.getNotification().getLargeIcon() != null) modernArtwork++;
            }
            // Artwork can be omitted from a system snapshot. Keep the card and resolve its image on demand.
            if (RecommendationsUtil.isRecommendation(sbn)) {
                this.mManager.addNotification(sbn);
                // if (BuildConfig.DEBUG) Log.d(this.mTag, " onFetchExistingNotifications +++ isRecommendation: ADD +++ " + i);
            } else if (RecommendationsUtil.isCaptivePortal(getApplicationContext(), sbn)) {
                this.mManager.addCaptivePortalNotification(sbn);
            }
        }
        Log.i(mTag, "Recommendation snapshot: total=" + notifications.length + ", categories=" + categories
                + ", legacyArtwork=" + legacyArtwork + ", modernArtwork=" + modernArtwork);
    }

    public void onListenerConnected() {
        mListenerConnected = true;
        if (VERSION.SDK_INT >= 23) {
            requestInterruptionFilter(4);
        } else if (VERSION.SDK_INT >= 21) {
            requestListenerHints(1);
        }
        this.mManager.sendConnectionStatus(true);
    }

    @Override
    public void onListenerDisconnected() {
        invalidateNotificationFetch();
        this.mManager.sendConnectionStatus(false);
        super.onListenerDisconnected();
    }

    public IBinder onBind(Intent intent) {
        if ("android.service.notification.NotificationListenerService".equals(intent.getAction())) {
            return super.onBind(intent);
        }
        return null;
    }

    public boolean onUnbind(Intent intent) {
        if ("android.service.notification.NotificationListenerService".equals(intent.getAction())) {
            invalidateNotificationFetch();
            this.mManager.sendConnectionStatus(false);
        }
        return super.onUnbind(intent);
    }

    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) {
            return;
        }
        if (mFetchingNotifications) {
            mPendingNotifications.put(sbn.getKey(), sbn);
        }
        // sbn.getUser().equals(this.mCurrentUser)
        if (RecommendationsUtil.isRecommendation(sbn)) {
            RecommendationsUtil.restoreLargeIcon(this, sbn.getNotification());
            this.mManager.addNotification(sbn);
        }
        if (RecommendationsUtil.isCaptivePortal(getApplicationContext(), sbn)) {
            this.mManager.addCaptivePortalNotification(sbn);
        }
    }

    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null) {
            return;
        }
        if (mFetchingNotifications) {
            mPendingNotifications.put(sbn.getKey(), null);
        }
        // && sbn.getUser().equals(this.mCurrentUser)
        if (RecommendationsUtil.isRecommendation(sbn)) {
            this.mManager.removeNotification(sbn);
        }
    }
}
