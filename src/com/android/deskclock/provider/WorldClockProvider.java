/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.deskclock.provider;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.preference.PreferenceManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.deskclock.data.City;
import com.android.deskclock.data.DataModel;

import java.util.List;

/**
 * Read-only provider exposing the world clocks selected in DeskClock so other system components
 * (such as the lock screen clock) can display them.
 */
public class WorldClockProvider extends ContentProvider {

    public static final String AUTHORITY_SUFFIX = ".worldclock";
    public static final String PATH_SELECTED_CITIES = "selected_cities";

    public static final String COLUMN_ID = "_id";
    public static final String COLUMN_CITY_ID = "city_id";
    public static final String COLUMN_NAME = "name";
    public static final String COLUMN_TIME_ZONE = "timezone";
    public static final String COLUMN_IS_HOME = "is_home";

    private static final int SELECTED_CITIES = 1;

    private final UriMatcher mUriMatcher = new UriMatcher(UriMatcher.NO_MATCH);

    public static Uri getSelectedCitiesUri(Context context) {
        return Uri.parse("content://" + context.getPackageName() + AUTHORITY_SUFFIX
                + "/" + PATH_SELECTED_CITIES);
    }

    @Override
    public boolean onCreate() {
        final Context context = getContext();
        if (context == null) {
            return false;
        }
        mUriMatcher.addURI(context.getPackageName() + AUTHORITY_SUFFIX, PATH_SELECTED_CITIES,
                SELECTED_CITIES);
        initDataModel(context);
        return true;
    }

    private static void initDataModel(Context context) {
        final Context storageContext = context.createDeviceProtectedStorageContext();
        final SharedPreferences prefs = storageContext.getSharedPreferences(
                PreferenceManager.getDefaultSharedPreferencesName(storageContext),
                Context.MODE_PRIVATE);
        DataModel.getDataModel().init(context.getApplicationContext(), prefs);
    }

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
            @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        if (mUriMatcher.match(uri) != SELECTED_CITIES) {
            throw new IllegalArgumentException("Unknown URI " + uri);
        }

        final Context context = getContext();
        if (context == null) {
            return null;
        }
        initDataModel(context);

        final MatrixCursor cursor = new MatrixCursor(new String[] {
                COLUMN_ID,
                COLUMN_CITY_ID,
                COLUMN_NAME,
                COLUMN_TIME_ZONE,
                COLUMN_IS_HOME
        });

        final Runnable populate = () -> {
            final DataModel dm = DataModel.getDataModel();
            int row = 0;
            if (dm.getShowHomeClock()) {
                final City home = dm.getHomeCity();
                cursor.addRow(new Object[] { row++, home.getId(), home.getName(),
                        home.getTimeZone().getID(), 1 });
            }

            final List<City> selected = dm.getSelectedCities();
            for (City city : selected) {
                cursor.addRow(new Object[] { row++, city.getId(), city.getName(),
                        city.getTimeZone().getID(), 0 });
            }
        };

        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            populate.run();
        } else {
            final java.util.concurrent.CountDownLatch latch =
                    new java.util.concurrent.CountDownLatch(1);
            final java.util.concurrent.atomic.AtomicReference<Throwable> error =
                    new java.util.concurrent.atomic.AtomicReference<>();
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                try {
                    populate.run();
                } catch (Throwable t) {
                    error.set(t);
                } finally {
                    latch.countDown();
                }
            });
            try {
                latch.await(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            final Throwable t = error.get();
            if (t instanceof RuntimeException) {
                throw (RuntimeException) t;
            } else if (t != null) {
                throw new RuntimeException(t);
            }
        }

        cursor.setNotificationUri(context.getContentResolver(), uri);
        return cursor;
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        if (mUriMatcher.match(uri) == SELECTED_CITIES) {
            return "vnd.android.cursor.dir/worldclock";
        }
        throw new IllegalArgumentException("Unknown URI " + uri);
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        throw new UnsupportedOperationException("Read-only provider");
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection,
            @Nullable String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider");
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection,
            @Nullable String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider");
    }
}
