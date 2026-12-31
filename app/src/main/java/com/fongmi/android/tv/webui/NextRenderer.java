package com.fongmi.android.tv.webui;

import android.graphics.Color;
import android.view.View;
import android.widget.ImageView;
import androidx.annotation.NonNull;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.ui.AppPalette;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.model.GlideUrl;
import com.facebook.react.ReactHost;
import com.facebook.react.ReactPackage;
import com.facebook.react.bridge.NativeModule;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;
import com.facebook.react.bridge.ReactMethod;
import com.facebook.react.defaults.DefaultNewArchitectureEntryPoint;
import com.facebook.react.defaults.DefaultReactHost;
import com.facebook.react.interfaces.fabric.ReactSurface;
import com.facebook.react.shell.MainReactPackage;
import com.facebook.react.soloader.OpenSourceMergedSoMapping;
import com.facebook.react.uimanager.SimpleViewManager;
import com.facebook.react.uimanager.ThemedReactContext;
import com.facebook.react.uimanager.ViewManager;
import com.facebook.react.uimanager.annotations.ReactProp;
import com.facebook.soloader.SoLoader;

import java.io.IOException;
import java.util.List;

/** Android host for the packaged TypeScript bundle. No Metro or WebView is needed at runtime. */
final class NextRenderer {
    private static ReactHost host;
    private static int hostDensity;
    private final NativeAppActivity activity;
    private final ReactSurface surface;

    static NextRenderer create(NativeAppActivity activity) {
        int density = activity.getResources().getDisplayMetrics().densityDpi;
        if (host == null) {
            try {
                SoLoader.init(activity.getApplicationContext(), OpenSourceMergedSoMapping.INSTANCE);
            } catch (IOException failure) {
                throw new IllegalStateException("无法初始化播放界面", failure);
            }
            DefaultNewArchitectureEntryPoint.load();
            host = DefaultReactHost.getDefaultReactHost(activity.getApplicationContext(),
                    List.of(new MainReactPackage(), new Bindings()), "index", "index.android.bundle",
                    null, null, false, List.of(), error -> { throw new IllegalStateException(error); }, null);
        } else if (density != hostDensity && "leanback".equals(com.fongmi.android.tv.BuildConfig.FLAVOR)) {
            // The previous React instance measured its cached text at the old TV density.
            host.reload("TV display density changed");
        }
        hostDensity = density;
        return new NextRenderer(activity);
    }

    private NextRenderer(NativeAppActivity activity) {
        this.activity = activity;
        surface = host.createSurface(activity, "QingyuNext", AppPalette.props(activity));
    }

    View view() { return surface.getView(); }
    void start() { surface.start(); }
    void resume() { host.onHostResume(activity); }
    void pause() { host.onHostPause(activity); }
    void close() {
        surface.stop();
        host.onHostDestroy(activity);
    }
    void changed() { host.onConfigurationChanged(activity); }
    void send(String event, String json) {
        var context = host.getCurrentReactContext();
        if (context != null && context.hasActiveReactInstance()) context.emitDeviceEvent(event, json);
    }

    private static final class Bindings implements ReactPackage {
        @Override public List<NativeModule> createNativeModules(@NonNull ReactApplicationContext context) {
            return List.of(new AppBridge(context));
        }
        @Override public List<ViewManager> createViewManagers(@NonNull ReactApplicationContext context) {
            return List.of(new PosterManager(), new IconManager());
        }
    }

    public static final class AppBridge extends ReactContextBaseJavaModule {
        AppBridge(ReactApplicationContext context) { super(context); }
        @NonNull @Override public String getName() { return "QingyuApp"; }
        @ReactMethod public void postMessage(String message) {
            var context = getReactApplicationContext();
            context.runOnUiQueueThread(() -> {
                if (context.getCurrentActivity() instanceof NativeAppActivity app && !app.isDestroyed())
                    app.receive(message);
            });
        }
    }

    /** Navigation icons and the app logo use local Android resources. */
    public static final class IconManager extends SimpleViewManager<ImageView> {
        @NonNull @Override public String getName() { return "QingyuIcon"; }
        @NonNull @Override protected ImageView createViewInstance(@NonNull ThemedReactContext context) {
            return new ImageView(context);
        }

        @ReactProp(name = "symbol")
        public void setSymbol(ImageView view, String name) {
            view.setImageResource(switch (name == null ? "" : name) {
                case "home" -> R.drawable.qy_home;
                case "homeFilled" -> R.drawable.qy_home_filled;
                case "history" -> R.drawable.qy_history;
                case "historyFilled" -> R.drawable.qy_history_filled;
                case "favorite" -> R.drawable.qy_favorite;
                case "favoriteFilled" -> R.drawable.qy_favorite_filled;
                case "person" -> R.drawable.qy_person;
                case "personFilled" -> R.drawable.qy_person_filled;
                case "back" -> R.drawable.qy_back;
                case "search" -> R.drawable.qy_search;
                case "chevron" -> R.drawable.qy_chevron;
                case "settings" -> R.drawable.qy_settings;
                case "network" -> R.drawable.qy_network;
                case "brand" -> R.mipmap.ic_launcher;
                case "play" -> R.drawable.qy_play;
                case "live" -> R.drawable.qy_live;
                case "folder" -> R.drawable.qy_folder;
                case "download" -> R.drawable.qy_download;
                case "close" -> R.drawable.qy_close;
                case "trash" -> R.drawable.qy_trash;
                case "layers" -> R.drawable.qy_layers;
                case "tune" -> R.drawable.qy_tune;
                case "check" -> R.drawable.qy_check;
                case "cast" -> R.drawable.qy_cast;
                case "captions" -> R.drawable.qy_captions;
                case "fullscreen" -> R.drawable.qy_fullscreen;
                case "sort" -> R.drawable.qy_sort;
                case "info" -> R.drawable.qy_info;
                case "cloud" -> R.drawable.qy_cloud;
                case "refresh" -> R.drawable.qy_refresh;
                case "plus" -> R.drawable.qy_plus;
                default -> 0;
            });
        }

        @ReactProp(name = "ink")
        public void setInk(ImageView view, String color) {
            if (color == null) view.clearColorFilter();
            else view.setColorFilter(Color.parseColor(color));
        }
    }

    public static final class PosterManager extends SimpleViewManager<ImageView> {
        @NonNull @Override public String getName() { return "QingyuPoster"; }
        @NonNull @Override protected ImageView createViewInstance(@NonNull ThemedReactContext context) {
            ImageView image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            return image;
        }
        @ReactProp(name = "token")
        public void setToken(ImageView view, String token) {
            // Fabric can release a surface after Android has destroyed its Activity.
            var images = Glide.with(view.getContext().getApplicationContext());
            images.clear(view);
            view.setImageDrawable(null);
            if (token == null || !(view.getContext() instanceof ThemedReactContext context)
                    || !(context.getCurrentActivity() instanceof NativeAppActivity app) || app.isDestroyed() || app.isFinishing()) return;
            var request = app.poster(token);
            if (request == null) return;
            Object model = request.url().startsWith("data:image/") ? request.url()
                    : new GlideUrl(request.url(), request::headers);
            images.load(model).into(view);
        }
        @Override public void onDropViewInstance(@NonNull ImageView image) {
            Glide.with(image.getContext().getApplicationContext()).clear(image);
            super.onDropViewInstance(image);
        }
    }
}
