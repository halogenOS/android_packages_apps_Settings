/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.settings.dream;

import android.content.res.Resources;

import com.android.settings.R;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * A collection of shared utility methods to work with dream settings.
 */
public class DreamUtils {
    static String[] getWhenToDreamEntries(Resources resources) {
        return resources.getStringArray(
                resources.getBoolean(com.android.internal.R.bool.config_dreamsEnabledOnBattery)
                        ? R.array.when_to_start_screensaver_entries
                        : R.array.when_to_start_screensaver_entries_no_battery);
    }


    public static String[] getWhenToDreamKeys(Resources resources) {
        return resources.getStringArray(
                resources.getBoolean(com.android.internal.R.bool.config_dreamsEnabledOnBattery)
                        ? R.array.when_to_start_screensaver_values
                        : R.array.when_to_start_screensaver_values_no_battery);
    }

    /** Returns the when-to-dream options the device offers. */
    public static int[] getWhenToDreamOptions(Resources resources) {
        return Arrays.stream(getWhenToDreamKeys(resources))
                .filter(key -> isWhenToDreamOffered(resources, key))
                .mapToInt(DreamSettings::getSettingFromPrefKey)
                .toArray();
    }

    /**
     * Whether the device offers the when-to-dream option with this key. Starting while postured
     * is offered where config_posturing_supported says the device detects posture.
     */
    static boolean isWhenToDreamOffered(Resources resources, String key) {
        return !DreamSettings.WHILE_POSTURED_ONLY.equals(key)
                || resources.getBoolean(R.bool.config_posturing_supported);
    }

    /**
     * Returns the intersection between the supported and available low light display behaviors.
     * Supported behaviors is defined as the set of low light display behaviors that the device has
     * declared is available. Available behaviors is defined as the set of low light behaviors the
     * platform offers. Note that the supported list is not used directly in case the available
     * options is more restrictive or the values do not exist.
     */
    public static Set<String> getLowLightBehaviors(Resources resources) {
        final Set<String> values = new HashSet<>(Arrays.asList(
                resources.getStringArray(R.array.low_light_display_behavior_supported_values)));

        values.retainAll(Arrays.asList(
                resources.getStringArray(R.array.low_light_display_behavior_values)));

        return values;
    }
}
