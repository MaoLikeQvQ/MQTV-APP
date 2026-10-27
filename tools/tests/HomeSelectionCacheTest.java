import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.util.List;

/** Runs against the actual R8 APK with Android app_process, without touching app data. */
public final class HomeSelectionCacheTest {
    public static void main(String[] args) {
        try { run(args); }
        catch (Throwable error) {
            error.printStackTrace();
            System.exit(1);
        }
    }

    private static void run(String[] args) throws Exception {
        String modelName = args.length == 0
                ? "com.fongmi.android.tv.api.config.MobileHomeFeed$SavedSelection" : args[0];
        java.lang.Class<?> model = java.lang.Class.forName(modelName);
        java.lang.Class<?> gsonClass = java.lang.Class.forName("com.google.gson.Gson");
        Object gson = gsonClass.getConstructor().newInstance();
        Method read = gsonClass.getMethod("fromJson", String.class, java.lang.Class.class);
        Method write = gsonClass.getMethod("toJson", Object.class);
        Field categories = field(model, "categories", "i");
        check(categories.getGenericType() instanceof ParameterizedType, "Category generic type was stripped by R8");
        String category = "[{\"type_id\":\"20\",\"type_name\":\"国产动漫\"}]";
        String named = "{\"siteKey\":\"test-source\",\"identity\":\"test-identity\",\"categories\":"
                + category + ",\"checkedAt\":123456789,\"latency\":123}";
        String legacy = "{\"c\":\"test-source\",\"h\":\"test-identity\",\"i\":"
                + category + ",\"j\":123456789,\"k\":123}";
        for (String json : new String[]{named, legacy}) {
            Object saved = read.invoke(gson, json, model);
            verify(model, categories, saved);
            String encoded = (String) write.invoke(gson, saved);
            check(encoded.contains("\"categories\""), "New cache must use stable field names");
            verify(model, categories, read.invoke(gson, encoded, model));
        }
        System.out.println("PASS: R8 category type, named cache, legacy 6.0.1 cache, and save/restore round trips");
    }

    private static void verify(java.lang.Class<?> model, Field categories, Object saved) throws Exception {
        check("test-source".equals(field(model, "siteKey", "c").get(saved)), "Lost source key");
        check("test-identity".equals(field(model, "identity", "h").get(saved)), "Lost source identity");
        check(Long.valueOf(123456789).equals(field(model, "checkedAt", "j").get(saved)), "Lost cache timestamp");
        check(Long.valueOf(123).equals(field(model, "latency", "k").get(saved)), "Lost source latency");
        List<?> types = (List<?>) categories.get(saved);
        check(types != null && types.size() == 1, "Lost categories");
        Object type = types.get(0);
        check(type.getClass().getName().equals("com.fongmi.android.tv.bean.Class"), "Category restored as " + type.getClass());
        check("20".equals(type.getClass().getMethod("getTypeId").invoke(type)), "Lost category ID");
        check("国产动漫".equals(type.getClass().getMethod("getTypeName").invoke(type)), "Lost category name");
    }

    private static Field field(java.lang.Class<?> model, String name, String legacy) throws Exception {
        Field field;
        try { field = model.getDeclaredField(name); }
        catch (NoSuchFieldException e) { field = model.getDeclaredField(legacy); }
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
