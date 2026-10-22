package com.fongmi.quickjs.method;

import com.fongmi.quickjs.utils.DrpyParser;
import com.fongmi.quickjs.utils.JSUtil;
import com.whl.quickjs.wrapper.QuickJSContext;

/** Supply missing host functions without replacing a site's own JAR bindings. */
public final class DrpyHost {

    public static void install(QuickJSContext ctx) {
        DrpyParser parser = new DrpyParser();
        if (missing(ctx, "pdfh")) ctx.getGlobalObject().setProperty("pdfh", args -> parser.pdfh(arg(args, 0), arg(args, 1)));
        if (missing(ctx, "pdfa")) ctx.getGlobalObject().setProperty("pdfa", args -> JSUtil.toArray(ctx, parser.pdfa(arg(args, 0), arg(args, 1))));
        if (missing(ctx, "pd")) ctx.getGlobalObject().setProperty("pd", args -> parser.pd(arg(args, 0), arg(args, 1), arg(args, 2)));
        if (missing(ctx, "pdfl")) ctx.getGlobalObject().setProperty("pdfl", args -> JSUtil.toArray(ctx, parser.pdfl(arg(args, 0), arg(args, 1), arg(args, 2), arg(args, 3), arg(args, 4))));
    }

    private static boolean missing(QuickJSContext ctx, String name) {
        return !Boolean.TRUE.equals(ctx.evaluate("typeof " + name + " === 'function'"));
    }

    private static String arg(Object[] args, int index) {
        return index >= args.length || args[index] == null ? "" : args[index].toString();
    }
}
