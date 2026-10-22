package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.os.Bundle;
import androidx.recyclerview.widget.AsyncListDiffer;
import androidx.recyclerview.widget.ListUpdateCallback;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.ui.adapter.BaseItemCallback;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Exercises nullable legacy records without writing the user's database. */
public class HistoryRegressionProbe extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            History old = new History(), next = new History();
            old.setKey("null-history"); next.setKey("null-history");
            check(old.isSameContent(next), "both-null history");
            check(old.getVodFlag().isEmpty(), "null history flag");
            next.setVodName("updated");
            check(!old.isSameContent(next) && !next.isSameContent(old), "null to name");
            next.setVodName(null); next.setVodPic("poster");
            check(!old.isSameContent(next) && !next.isSameContent(old), "null to poster");
            next.setVodPic(null); next.setCreateTime(1);
            check(!old.isSameContent(next), "timestamp update");
            next.setCreateTime(0);
            CountDownLatch first = new CountDownLatch(1), second = new CountDownLatch(1);
            AsyncListDiffer<History> differ = new AsyncListDiffer<>(new ListUpdateCallback() {
                public void onInserted(int p, int c) {}
                public void onRemoved(int p, int c) {}
                public void onMoved(int f, int t) {}
                public void onChanged(int p, int c, Object payload) {}
            }, new androidx.recyclerview.widget.AsyncDifferConfig.Builder<History>(new BaseItemCallback<History>()).build());
            runOnMainSync(() -> differ.submitList(List.of(old), first::countDown));
            check(first.await(5, TimeUnit.SECONDS), "initial list callback");
            runOnMainSync(() -> differ.submitList(List.of(next), second::countDown));
            check(second.await(5, TimeUnit.SECONDS), "async diff callback for null fields");
            check(differ.getCurrentList().get(0) == next, "new snapshot applied");
            Keep a = new Keep(), b = new Keep();
            check(a.isSameContent(b), "both-null keep");
            b.setVodName("updated");
            check(!a.isSameContent(b) && !b.isSameContent(a), "keep null to name");
            b.setVodName(null); b.setVodPic("poster");
            check(!a.isSameContent(b) && !b.isSameContent(a), "keep null to poster");
            result.putString("result", "PASS");
            result.putString("coverage", "nullable history/keep, symmetric content changes, timestamp, AsyncListDiffer background comparison");
        } catch (Throwable e) {
            result.putString("result", "FAIL"); result.putString("error", e.toString());
        }
        finish(0, result);
    }
}
