package dev.saltmotion.editor;

import androidx.compose.runtime.Composer;
import androidx.compose.ui.Modifier;
import androidx.compose.ui.layout.ContentScale;
import androidx.compose.ui.text.TextStyle;
import com.xuncorp.spw.workshop.api.hook.UiHookCall;
import kotlin.jvm.functions.*;
import java.lang.reflect.*;
import java.security.MessageDigest;
import java.util.*;

/** Fingerprinted Steam host contracts. Native UI calls use the host class loader. */
public final class HostUiBridge {
    public static final String COIL="com.skydoves.landscapist.coil3.\u037f", AUDIO="com.xuncorp.voxzen.image.AudioCoverImageKt";
    // Filled only after every class in a known editor contract has matched.
    public static String MENU, SCOPE, ROOT, ROOT_CONTENT, SCOPE_IMPL, IMAGE_COMPONENT, IMAGE_OPTIONS;
    private static ClassLoader loader(){try{return Class.forName("com.xuncorp.spw.workshop.api.WorkshopApi").getClassLoader();}catch(Exception e){throw new IllegalStateException(e);}}
    private static final String SALT_UI = "com.moriafly.salt.ui.";
    private static final String LEGACY_THEME = "androidx.compose.ui.\u02b0";
    private static final String LEGACY_TEXT_STYLES = "androidx.compose.ui.\u02b2";
    private static final String LEGACY_MENU_LABEL = "com.xuncorp.voxzen.ui.component.\u052c";
    private static MenuLayout menuLayout;
    private enum MenuLayout { LEGACY, SALT_120, SALT_121 }

    public record AudioCoverCallsite(String caller, int defaults, String hash) {}
    private static final List<AudioCoverCallsite> AUDIO_COVER_121 = List.of(
        new AudioCoverCallsite("androidx.compose.ui.\u0510", 20, "99ec0858de9d0120a17f68d086fe031c718682a6ad0b0f60cce2eb92e9ace568"), // Track row
        new AudioCoverCallsite("androidx.compose.ui.\u0768", 4, "521248efa13b14f7d1f68d4b68784d7e2b968a626e54bf2dcf0ced9e2b141c2d"), // Album page
        new AudioCoverCallsite("androidx.compose.ui.\u0103", 4, "955689f19b2bbb0ae5b387a81d40b8df0266dbef5ef0a128c7865f0e7891fbd4"), // Album cover
        new AudioCoverCallsite("androidx.compose.ui.\u054c", 4, "bde6a514799aca7e1d11d04a5130aa043ca9b003c8bc986ca4b5b4e5f7e01423")); // Artist cover
    public static final List<String> AUDIO_COVER_PARAMETERS = List.of("com.xuncorp.voxzen.image.AudioCover",
        "coil3.size.Size", "coil3.ImageLoader", Modifier.class.getName(), ContentScale.class.getName(), Function3.class.getName());


    private record Contract(String menu, String scope, String root, String rootContent,
                            String components, String options, MenuLayout layout, String[] hashes) {
        boolean nativeSlots() { return layout != MenuLayout.LEGACY; }
        String scopeImplementation() {
            return nativeSlots() ? SALT_UI + "popup.MenuEntryBuilder" : menu + "$\u037f";
        }

        String[] resources() {
            List<String> names = new ArrayList<>(List.of(menu, scope, scopeImplementation(),
                nativeSlots() ? SALT_UI + "TextKt" : LEGACY_MENU_LABEL, root, rootContent, AUDIO,
                nativeSlots() ? SALT_UI + "SaltTheme" : LEGACY_THEME,
                nativeSlots() ? SALT_UI + "SaltTextStyles" : LEGACY_TEXT_STYLES,
                nativeSlots() ? SALT_UI + "SaltColors" : "androidx.compose.ui.\u0374"));
            if (layout != MenuLayout.SALT_121) names.add(7, COIL);
            return names.toArray(String[]::new);
        }
    }
    private static final Contract[] CONTRACTS={
        new Contract("androidx.compose.ui.\u0996","androidx.compose.ui.\u0538","androidx.compose.ui.\u09b2","androidx.compose.ui.\u067f","androidx.compose.ui.\u0552","androidx.compose.ui.\u1050",MenuLayout.LEGACY,new String[]{
            "b27eac07dee1c8690efca65f190bf7f4afa9528afe61a379a37c035870e3d13d","2148fc6d61e938cf9da78b43f682fe9aa67fe032be1c98b769e804dbabb14c93","f4788e37ce72d40be6ea350895d3c4c57248badb5556eed0b21922c3f1495533","2d3d59080697b8dc8ad804c880a7389b03051ea5647fe26bee3e936811b6ab61","fa3201603076e0034a92ec9a6a12ff860be29008bd0a99c6a15914476a3736a2","b6546d4c32a26033f5631ae5b6f211e0534e5e12e8d9b9ad3a5f901718d7f8fd","f95fa3c5321a60dd8a7ba8f2049078f35267c03ef20195d78191b225e8665f24","657adc650688a15d9fc09278bc4f69689970f5e3d955f528862e77aff32a1966","dd711c261a18c43f16008239aafa7435cdfb9e2597322d31dc9e3d6e938b4e7a","9fc16e8a34740341e11238c2123b7f4163ca3bba1d0f922b204571f475214ed9","21061a02c1e51c33e9b6fe9cbc717f94c5a8460179380e361d502911e1e53dc4"}),
        new Contract("androidx.compose.ui.\u0e09","androidx.compose.ui.\u0924","androidx.compose.ui.\u0510","androidx.compose.ui.\u041a","androidx.compose.ui.\u0f4a","androidx.compose.ui.\u0e88",MenuLayout.LEGACY,new String[]{
            "2a142ea4085a821fd0a6380c4c2a1efc40becfe8cf075a89f42a1849d9998dac","50ee2f6c3c2ed2f6cc16fb5784124b366dc9605d40ba9fb31ab93b817c9da294","5c4020dcfa166843f9156fcdfe38d6aa451ca5be91e06217d729806a6d5816ad","112b4fdfc6f546e28a0f32169c3f0e8f5db6215b878c28095b4dd71007f91a66","114986345a4276b75c4ded15bda9ec90b30f26107454a4e4905d7a1607315bd8","e3a3e6a6f69a5001eff38b7d1bd919c7202e8a91cc2c6b3fd3d93f0b4bc145ac","b02d75c6aa43fbc3dec4f7f8ce32e72d5282aff4bda52bf0e0f6a67372980f38","064fe2674db8ce0078d69fd04e0e7034c2fabfddb7d36680544f1e8dbfe75a49","809dd0511313f76bb3ee445958397e489bb5e7c857e933c17bf2d3180eabbd34","9fc16e8a34740341e11238c2123b7f4163ca3bba1d0f922b204571f475214ed9","21061a02c1e51c33e9b6fe9cbc717f94c5a8460179380e361d502911e1e53dc4"}),
        new Contract("androidx.compose.ui.\u057b", SALT_UI + "popup.PopupMenuScope",
            "androidx.compose.ui.\u01bb", "androidx.compose.ui.\u0149",
            "androidx.compose.ui.\u0f8b", "androidx.compose.ui.\u02cc", MenuLayout.SALT_120, new String[]{
            "8f6a1db39eb5b44c28f95819c7398441f002f43ddab777b4d76fe19073fea85c",
            "44dd29d3fd403036f07207a1f15debecb608173d87effa56e9394a30ffd5f9ed",
            "3c4ff6ec638f57d2bc72a5317d7d4797a70e701235a9c3acb7c80f061f3ef896",
            "aa6f8c864e8fd7531277c68473490a62fd0b80db534e1b1e4a7098bea9583464",
            "cf84d1b0e41ce5c42d8b48f6d1d0e19f0cb6665f5c0a315ff3d54155038bfb7e",
            "b8fb3aded1ccbdf6d65934e950dc08f3ab0e0b9f7e395897060cb7ce1c7ff22e",
            "883b3fea547f5dda6d5c5b4df5bd0072a56dad6ea535d089a047e81b0f5ab1a4",
            "f2dce0b3e637b65971716ea375c9d75b5b393dc5bb53248e2384310f4f027c07",
            "493412122fa5259559ceb6d3ccd372ae59a51cc2f0d156fcb40e6ce32bc4569c",
            "ef3823fb558c19a3ea219d577db4a9b5c6226256ae7c3db084ae3e070888b8de",
            "bc98563ad9d8c17fd3dc391a1bcef160f621cbed1fcd430454e4caa9463d3a1d"
        }),
        new Contract("androidx.compose.ui.\u0236", SALT_UI + "popup.PopupMenuScope",
            "androidx.compose.ui.\u07da", "androidx.compose.ui.\u0117", null, null, MenuLayout.SALT_121, new String[]{
            "dffc8d7017b31e9ddbf02f4b93dfaada2b75d1d8c53072167377842d7a5a709e",
            "ba4dd93af2b9075b05cd55a289745b925aef0dad18c5b772584276371247ac43",
            "a0ae44565dbd2b9f43736458a60e725a7b6dcff505be3af64e44f23520490506",
            "aa6f8c864e8fd7531277c68473490a62fd0b80db534e1b1e4a7098bea9583464",
            "e175c5d1e6126945527ad80ebea20c10486e2fa81e2a99d15d5a43982fd98949",
            "1c341fe25f9ea8bc2e9d99ddc59caadc2f9b66c23e980ae0eef55bfdd3c2e4b6",
            "db2762edd46c54d28c8ed9d9748ca02fc8a5423e7e806b96d1643c38d16787c4",
            "493412122fa5259559ceb6d3ccd372ae59a51cc2f0d156fcb40e6ce32bc4569c",
            "4c7d4a08b1fdcfc438c65810af7a1a71d37752dd88ad1ab45f84986881d66f20",
            "bc98563ad9d8c17fd3dc391a1bcef160f621cbed1fcd430454e4caa9463d3a1d"
        })
    };
    public static synchronized void verify() throws Exception {
        for (Contract contract : CONTRACTS) {
            String[] names = contract.resources();
            boolean matches = true;
            for (int index = 0; index < names.length; index++) {
                if (!matchesFingerprint(names[index], contract.hashes[index])) { matches = false; break; }
            }
            if (!matches) continue;
            if (contract.layout == MenuLayout.SALT_121) {
                for (var callsite : AUDIO_COVER_121) {
                    if (!matchesFingerprint(callsite.caller(), callsite.hash())) { matches = false; break; }
                }
                if (!matches) continue;
            }
            MENU = contract.menu;
            SCOPE = contract.scope;
            ROOT = contract.root;
            ROOT_CONTENT = contract.rootContent;
            SCOPE_IMPL = contract.scopeImplementation();
            IMAGE_COMPONENT = contract.components;
            IMAGE_OPTIONS = contract.options;
            menuLayout = contract.layout;
            return;
        }
        throw new IllegalStateException("Unsupported cover editor contract");
    }

    private static boolean matchesFingerprint(String type, String expected) throws Exception {
        try (var input = loader().getResourceAsStream(type.replace('.', '/') + ".class")) {
            return input != null && HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(input.readAllBytes())).equals(expected);
        }
    }

    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final String ALBUM_BUILDER_120 = "(Ljava/util/Set;Lcom/xuncorp/voxzen/data/entity/Track;"
        + "Landroidx/compose/ui/\u0299;Lcom/xuncorp/voxzen/ui/navigation/Navigator;Ljava/util/List;"
        + "Ljava/util/List;Ljava/util/List;Lkotlinx/coroutines/CoroutineScope;Landroidx/compose/ui/\u017b;"
        + "Landroidx/compose/ui/\u03b7;Landroidx/compose/ui/platform/Clipboard;Lcom/moriafly/salt/ui/popup/PopupState;"
        + "Lcom/moriafly/salt/ui/popup/PopupState;Lcom/moriafly/salt/ui/popup/PopupMenuScope;)Lkotlin/Unit;";

    private static final String ALBUM_BUILDER_121 = ALBUM_BUILDER_120
        .replace("\u0299", "\u057f").replace("\u017b", "\u10bf").replace("\u03b7", "\u023c");

    public static boolean usesNativeMenuSlots() { return menuLayout != MenuLayout.LEGACY; }
    public static List<AudioCoverCallsite> audioCoverCallsites() {
        return menuLayout == MenuLayout.SALT_121 ? AUDIO_COVER_121 : List.of();
    }
    public static String itemMethod() { return usesNativeMenuSlots() ? "item" : "\u037f"; }
    public static int itemClickArgument() { return usesNativeMenuSlots() ? 1 : 0; }
    public static List<String> itemParameters() {
        return Arrays.stream(itemParameterTypes()).map(Class::getName).toList();
    }

    private static Class<?>[] itemParameterTypes() {
        return switch (menuLayout) {
            case LEGACY -> new Class<?>[]{Function0.class, boolean.class, Function2.class};
            case SALT_120 -> new Class<?>[]{Function2.class, Function0.class, Modifier.class, Function2.class,
                Function2.class, boolean.class, boolean.class};
            case SALT_121 -> new Class<?>[]{Function2.class, Function0.class, Modifier.class, Function2.class,
                Function2.class, Function2.class, boolean.class, boolean.class};
        };
    }

    public static boolean afterAlbumCall() {
        return WALKER.walk(frames -> frames.limit(32).anyMatch(frame ->
            frame.getClassName().equals(MENU) && frame.getMethodName().equals("\u037f") && switch (menuLayout) {
                case LEGACY -> frame.getByteCodeIndex() == 76;
                case SALT_120 -> frame.getByteCodeIndex() == 72 && frame.getDescriptor().equals(ALBUM_BUILDER_120);
                case SALT_121 -> frame.getByteCodeIndex() == 74 && frame.getDescriptor().equals(ALBUM_BUILDER_121);
            }));
    }
    public static Object selectedTrack(Object callback)throws Exception {
        for(var field:callback.getClass().getDeclaredFields())if(field.getType().getName().equals("com.xuncorp.voxzen.data.entity.Track")){field.setAccessible(true);return field.get(callback);}
        return null;
    }
    public static void addMenuItem(Object scope, Function0<?> click, Function2<?,?,?> content,
                                   Function2<?,?,?> icon) throws Exception {
        Method item = loader().loadClass(SCOPE).getMethod(itemMethod(), itemParameterTypes());
        switch (menuLayout) {
            case LEGACY -> item.invoke(scope, click, true, content);
            case SALT_120 -> item.invoke(scope, content, click, Modifier.Companion, icon, null, true, true);
            case SALT_121 -> item.invoke(scope, content, click, Modifier.Companion, icon, null, null, true, true);
        }
    }
    public static void menuLabel(String title,Function2<?,?,?> icon,Composer composer)throws Exception {
        if (usesNativeMenuSlots()) {
            ModernTheme.MENU_TEXT.invoke(null, title, null, 0L, 0L, null, null, null, 0L, null, null,
                0L, 0, false, 0, 0, null, null, composer, 0, 0, 131070);
        } else {
            loader().loadClass(LEGACY_MENU_LABEL).getMethod("\u037f",String.class,Modifier.class,Function2.class,
                boolean.class,Composer.class,int.class,int.class).invoke(null,title,null,icon,false,composer,0,10);
        }
    }
    public static long[] colors(Composer composer)throws Exception {
        Object colors = usesNativeMenuSlots() ? ModernTheme.COLORS.invoke(ModernTheme.THEME, composer, 0)
            : loader().loadClass(LEGACY_THEME).getMethod("\u0528",Composer.class).invoke(null,composer);
        String[] names = usesNativeMenuSlots() ? ModernTheme.COLOR_GETTERS : new String[] {"\u037f","\u0528","\u0529","\u052a","\u052b","\u052c","\u052d","\u052e","\u052f","\u0560","\u0588"};
        long[] result=new long[names.length];for(int i=0;i<names.length;i++)result[i]=(Long)colors.getClass().getMethod(names[i]).invoke(colors);return result;
    }
    private static final class Typography {
        static final Method STYLES, BODY;
        static {
            try {
                STYLES=loader().loadClass(LEGACY_THEME).getMethod("\u0529",Composer.class);
                BODY=loader().loadClass(LEGACY_TEXT_STYLES).getMethod("\u037f");
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }
    private static final class ModernTheme {
        static final Object THEME;
        static final Method STYLES, BODY, COLORS, MENU_TEXT;
        static final String[] COLOR_GETTERS = Arrays.stream(new String[] {
            "Highlight", "Text", "SubText", "Background", "SubBackground", "Popup", "Stroke",
            "OnHighlight", "Success", "Warning", "Error"
        }).map(name -> "get" + name + "-0d7_KjU").toArray(String[]::new);

        static {
            try {
                Class<?> theme = loader().loadClass(SALT_UI + "SaltTheme");
                THEME = theme.getField("INSTANCE").get(null);
                STYLES = theme.getMethod("getTextStyles",Composer.class,int.class);
                BODY = loader().loadClass(SALT_UI + "SaltTextStyles").getMethod("getMain");
                COLORS = theme.getMethod("getColors",Composer.class,int.class);
                MENU_TEXT = Arrays.stream(loader().loadClass(SALT_UI + "TextKt").getMethods())
                    .filter(method -> method.getName().equals("Text--4IGK_g") && method.getParameterCount() == 21
                        && method.getParameterTypes()[0] == String.class)
                    .findFirst().orElseThrow();
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }
    /** Read the active SaltTheme composition local; never cache its current font selection. */
    public static TextStyle textStyle(Composer composer)throws Exception {
        if (usesNativeMenuSlots()) return (TextStyle) ModernTheme.BODY.invoke(ModernTheme.STYLES.invoke(ModernTheme.THEME,composer,0));
        return (TextStyle)Typography.BODY.invoke(Typography.STYLES.invoke(null,composer));
    }
    public static String coverPath(UiHookCall call)throws Exception {
        Object request=((Function0<?>)call.getArgument(0)).invoke();
        return audioCoverPath(request.getClass().getMethod("\u0528").invoke(request));
    }
    public static String audioCoverPath(Object data) throws Exception {
        if(data==null||!data.getClass().getName().equals("com.xuncorp.voxzen.image.AudioCover"))return null;
        Object vri=data.getClass().getMethod("getVri").invoke(data);
        return (String)vri.getClass().getMethod("\u037f").invoke(vri);
    }
    /** Use the original default argument mask of the verified caller. Reflection is outside the replaced callsite. */
    public static void originalAudioCover(UiHookCall call, Composer composer, int defaults) throws Exception {
        Object[] args = new Object[9];
        for (int i = 0; i < 6; i++) args[i] = call.getArgument(i);
        args[6] = composer;
        args[7] = 0;
        args[8] = defaults;
        AudioCoverRenderer.METHOD.invoke(null, args);
    }

    private static final class AudioCoverRenderer {
        static final Method METHOD;
        static {
            try {
                ClassLoader host = loader();
                METHOD = host.loadClass(AUDIO).getMethod("AudioCoverImage",
                    host.loadClass(AUDIO_COVER_PARAMETERS.get(0)), host.loadClass(AUDIO_COVER_PARAMETERS.get(1)),
                    host.loadClass(AUDIO_COVER_PARAMETERS.get(2)), Modifier.class, ContentScale.class, Function3.class,
                    Composer.class, int.class, int.class);
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }

    public static ContentScale contentScale(UiHookCall call)throws Exception {
        Object options=call.getArgument(4);
        for(var method:options.getClass().getMethods())if(method.getReturnType()==ContentScale.class&&method.getParameterCount()==0)return (ContentScale)method.invoke(options);
        throw new IllegalStateException("ImageOptions ContentScale unavailable");
    }
    public static void originalCoil(UiHookCall call,Composer composer)throws Exception {
        Object[] args=new Object[13];for(int i=0;i<10;i++)args[i]=call.getArgument(i);args[10]=composer;args[11]=0;args[12]=488;
        Method selected=Arrays.stream(loader().loadClass(COIL).getMethods()).filter(m->m.getName().equals("\u037f")&&m.getParameterCount()==13&&m.getParameterTypes()[0]==Function0.class).findFirst().orElseThrow();
        selected.invoke(null,args);
    }
}
