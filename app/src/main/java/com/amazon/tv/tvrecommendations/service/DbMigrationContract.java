package com.amazon.tv.tvrecommendations.service;

import android.net.Uri;
import com.amazon.tv.leanbacklauncher.BuildConfig;

public interface DbMigrationContract {
    Uri CONTENT_UPDATE_URI = Uri.parse("content://" + BuildConfig.APPLICATION_ID + ".recommendations.migration/migrated");
    Uri CONTENT_URI = Uri.parse("content://" + BuildConfig.APPLICATION_ID + ".recommendations.migration/data");
}
