import com.xuncorp.spw.workshop.api.hook.UiHookCall;
import androidx.compose.runtime.Composer;
import androidx.compose.ui.Modifier;
import androidx.compose.ui.Alignment;
import androidx.compose.ui.layout.ContentScale;
import kotlin.jvm.functions.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Real host image models and isolated Coil loader, with disk caching disabled. */
public final class NativeCoverCall {
    public static final AtomicInteger nativeLoaderCalls=new AtomicInteger();
    private static ClassLoader host() throws ClassNotFoundException {
        return Class.forName("com.xuncorp.spw.workshop.api.WorkshopApi").getClassLoader();
    }

    private static Object audioCover(ClassLoader loader, String path, boolean modern) throws Exception {
        Class<?> vriType = loader.loadClass("com.xuncorp.spc.v.Vri");
        var constructor = loader.loadClass("com.xuncorp.spc.v.Vri$\u0529").getConstructor(String.class);
        constructor.setAccessible(true);
        Object vri = constructor.newInstance(path);
        Class<?> audioType = loader.loadClass("com.xuncorp.voxzen.image.AudioCover");
        if (modern) {
            Class<?> kind = loader.loadClass("com.xuncorp.voxzen.image.ArtworkKind");
            return audioType.getConstructor(vriType, long.class, long.class, int.class, kind)
                .newInstance(vri, 0L, 0L, 0, kind.getField("Cover").get(null));
        }
        return audioType.getConstructor(vriType, long.class, long.class, int.class).newInstance(vri, 0L, 0L, 0);
    }

    private static Object nativeImageLoader(ClassLoader loader, Class<?> contextType, Object context) throws Exception {
        Class<?> builder = loader.loadClass("coil3.ImageLoader$\u037f");
        Object instance = builder.getConstructor(contextType).newInstance(context);
        builder.getMethod("\u0528", Function0.class).invoke(instance, (Function0<Object>) () -> null);
        return builder.getMethod("\u0528").invoke(instance);
    }

    public static UiHookCall createAudio(Modifier modifier, String path) throws Exception {
        ClassLoader loader = host();
        Class<?> contextType = loader.loadClass("coil3.PlatformContext");
        Object context = contextType.getField("\u037f").get(null);
        Class<?> sizeType = loader.loadClass("coil3.size.Size");
        Object size = Arrays.stream(sizeType.getFields())
            .filter(field -> java.lang.reflect.Modifier.isStatic(field.getModifiers()) && field.getType() == sizeType)
            .findFirst().orElseThrow().get(null);
        return call(audioCover(loader, path, true), size, nativeImageLoader(loader, contextType, context),
            modifier, ContentScale.Companion.getCrop(), null);
    }

    public static UiHookCall create(Modifier modifier)throws Exception{
        ClassLoader loader = host();
        Object audio = audioCover(loader, "file:///D:/cover-scene-fixture.flac", false);
        Class<?> contextType=loader.loadClass("coil3.PlatformContext");Object context=contextType.getField("\u037f").get(null);
        Class<?> builderType=loader.loadClass("coil3.request.ImageRequest$\u037f");Object builder=builderType.getConstructor(contextType).newInstance(context);
        builderType.getMethod("\u037f",Object.class).invoke(builder,audio);
        Object request=builderType.getMethod("\u037f").invoke(builder);
        Class<?> optionsType=loader.loadClass(dev.saltmotion.editor.HostUiBridge.IMAGE_OPTIONS);
        Object options=optionsType.getConstructor(Alignment.class,ContentScale.class,float.class,long.class,String.class,int.class).newInstance(null,ContentScale.Companion.getCrop(),0f,0L,null,249);
        Object imageLoader = nativeImageLoader(loader, contextType, context);
        return call((Function0<Object>) () -> request, modifier, (Function2<Composer,Integer,Object>) (composer, flags) -> {
            nativeLoaderCalls.incrementAndGet();
            return imageLoader;
        }, null, options, null, null, null, null, null);
    }

    private static UiHookCall call(Object... raw) {
        return new UiHookCall(){
            public Object getThisObject(){return null;}
            public List<Object> getArguments(){return Arrays.asList(raw);}
            public Object getArgument(String name){throw new IllegalArgumentException(name);}
        };
    }
}
