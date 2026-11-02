package com.fongmi.android.tv.api.netdisk;

import com.fongmi.android.tv.api.config.NetdiskAccess;
import com.fongmi.android.tv.api.config.QuarkAuthorization;
import com.fongmi.android.tv.api.config.UcAuthorization;
import java.nio.file.Path;

/** 使用虚构授权验证四种独立授权状态，不读取本机账号。 */
public final class NetdiskAccessTest {
    public static void main(String[] args) {
        for (int mask = 0; mask < 4; mask++) {
            QuarkAuthorization.clear(); UcAuthorization.clear();
            boolean quark = (mask & 1) != 0, uc = (mask & 2) != 0;
            if (quark) QuarkAuthorization.use(Path.of(args[0], "quark-access.json"));
            if (uc) UcAuthorization.use(Path.of(args[0], "uc-access.json"));
            check(NetdiskAccess.sourceAllowed("玩偶", "mixed", "csp_Wogg"), quark || uc);
            check(NetdiskAccess.sourceAllowed("夸克", "quark", "csp_Quark"), quark);
            check(NetdiskAccess.sourceAllowed("UC网盘", "uc", "csp_UC"), uc);
            check(NetdiskAccess.sourceAllowed("普通视频", "cms", "https://example.test/api"), true);
            check(NetdiskAccess.lineAllowed("夸克 · 分享1"), quark);
            check(NetdiskAccess.lineAllowed("UC · 分享2"), uc);
            check(NetdiskAccess.episodeAllowed("https://pan.quark.cn/s/test"), quark);
            check(NetdiskAccess.episodeAllowed("https://drive.uc.cn/s/test"), uc);
            check(NetdiskAccess.episodeAllowed("quark-native:test"), quark);
            check(NetdiskAccess.episodeAllowed("uc-native:test"), uc);
            check(NetdiskAccess.episodeAllowed("https://cdn.example.test/quark/uc/video.m3u8"), true);
        }
        System.out.println("PASS independent Quark/UC authorization matrix for sources, lines, shares and native episodes");
    }
    private static void check(boolean actual, boolean expected) {
        if (actual != expected) throw new AssertionError("Unexpected authorization visibility");
    }
}
