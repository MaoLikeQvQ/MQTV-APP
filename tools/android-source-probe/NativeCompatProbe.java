package com.fongmi.android.tv.probe;

import android.app.Instrumentation;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.system.Os;
import android.system.OsConstants;

/** One engine per process so a native crash cannot be mistaken for a pass. */
final class NativeCompatProbe {
    static void run(Instrumentation test, Bundle args) {
        Bundle result = new Bundle();
        String engine = args.getString("nativeEngine");
        result.putString("engine", engine);
        result.putBoolean("is64Bit", Process.is64Bit());
        result.putInt("sdk", Build.VERSION.SDK_INT);
        result.putLong("pageSize", Os.sysconf(OsConstants._SC_PAGESIZE));
        try {
            if (!Process.is64Bit()) throw new AssertionError("Expected a 64-bit process");
            switch (engine) {
                case "quickjs": {
                    Class.forName("com.fongmi.quickjs.crawler.Loader").getConstructor().newInstance();
                    Class<?> type = Class.forName("com.whl.quickjs.wrapper.QuickJSContext");
                    Object context = type.getMethod("create").invoke(null);
                    try {
                        Object value = type.getMethod("evaluate", String.class).invoke(context, "21 * 2");
                        if (!(value instanceof Number) || ((Number) value).intValue() != 42)
                            throw new AssertionError("JavaScript result: " + value);
                    } finally {
                        type.getMethod("destroy").invoke(context);
                    }
                    break;
                }
                case "python": {
                    Class.forName("com.fongmi.chaquo.Loader").getConstructor().newInstance();
                    Class<?> python = Class.forName("com.chaquo.python.Python");
                    Object instance = python.getMethod("getInstance").invoke(null);
                    // Exercise native extensions used by Python sources, not just libpython loading.
                    for (String module : new String[]{"ssl", "sqlite3", "lxml.etree", "ujson", "Crypto.Cipher.AES"})
                        python.getMethod("getModule", String.class).invoke(instance, module);
                    Object builtins = python.getMethod("getModule", String.class).invoke(instance, "builtins");
                    String script = String.join("\n",
                            "from lxml import etree",
                            "from pyquery import PyQuery",
                            "assert etree.fromstring(b'<root><v>42</v></root>').xpath('string(v)') == '42'",
                            "assert PyQuery('<p class=ok>hello</p>')('.ok').text() == 'hello'",
                            "x=etree.XML(b'<xsl:stylesheet xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\" version=\"1.0\"><xsl:template match=\"/\"><ok/></xsl:template></xsl:stylesheet>')",
                            "assert etree.XSLT(x)(etree.XML(b'<a/>')).getroot().tag == 'ok'",
                            "import lzma, os, tempfile",
                            "fd, path = tempfile.mkstemp(suffix='.xml.xz')",
                            "try:",
                            "    with os.fdopen(fd, 'wb') as f: f.write(lzma.compress(b'<compressed>42</compressed>'))",
                            "    assert etree.parse(path).getroot().text == '42'",
                            "finally:",
                            "    os.unlink(path)");
                    Object globals = builtins.getClass().getMethod("callAttr", String.class, Object[].class).invoke(builtins, "dict", new Object[]{});
                    builtins.getClass().getMethod("callAttr", String.class, Object[].class).invoke(builtins, "exec", new Object[]{script, globals});
                    break;
                }
                case "thunder":
                    throw new UnsupportedOperationException("Thunder support has been removed");
                case "mpv":
                    System.loadLibrary("mpv");
                    System.loadLibrary("player");
                    break;
                case "ffmpeg":
                    System.loadLibrary("ffmpegJNI");
                    break;
                case "ass":
                    System.loadLibrary("exo_ass");
                    break;
                default:
                    throw new IllegalArgumentException("Unknown engine: " + engine);
            }
            result.putString("nativeResult", "PASS");
        } catch (Throwable error) {
            while (error.getCause() != null) error = error.getCause();
            result.putString("nativeResult", "FAIL: " + error.getClass().getSimpleName() + ": " + error.getMessage());
        }
        test.finish(0, result);
    }
}
