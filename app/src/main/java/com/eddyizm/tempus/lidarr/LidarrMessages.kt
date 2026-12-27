package com.eddyizm.tempus.lidarr

import android.content.Context
import com.eddyizm.tempus.R

object LidarrMessages {
    @JvmStatic
    fun error(context: Context, error: LidarrException): String = when (error.reason) {
        LidarrException.Reason.NOT_CONFIGURED -> context.getString(R.string.lidarr_error_not_configured)
        LidarrException.Reason.UNREACHABLE -> context.getString(R.string.lidarr_error_unreachable)
        LidarrException.Reason.UNAUTHORIZED -> context.getString(R.string.lidarr_error_unauthorized)
        LidarrException.Reason.NO_ROOT_FOLDER -> context.getString(R.string.lidarr_error_no_root_folder)
        LidarrException.Reason.REJECTED -> context.getString(R.string.lidarr_error_rejected, error.message.orEmpty())
    }

    @JvmStatic
    fun outcome(context: Context, outcome: LidarrOutcome, title: String?): String = when (outcome) {
        LidarrOutcome.REQUESTED -> context.getString(R.string.lidarr_requested, title.orEmpty())
        LidarrOutcome.SEARCH_RESTARTED -> context.getString(R.string.lidarr_search_restarted, title.orEmpty())
    }
}
