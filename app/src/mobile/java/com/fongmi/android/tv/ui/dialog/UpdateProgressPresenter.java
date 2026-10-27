package com.fongmi.android.tv.ui.dialog;

/** Receives native DownloadManager progress without owning the download itself. */
public interface UpdateProgressPresenter {
    void setProgress(int progress);
}
