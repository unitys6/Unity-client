package unity.modules;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a {@link Module} for {@link unity.core.ModuleManager}, which finds annotated classes by itself. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ModuleInfo {
    String id();

    String name();

    String description();

    Category category();

    /** The picture on its card: a name from the font atlas. */
    String icon();

    /** The version it came with, such as "1.2": its card says NEW until the next one. */
    String since() default "";

    /** On in a fresh install. */
    boolean enabled() default false;

    /** Not in the menu any more and always off. It stays because others build on it. */
    boolean shelved() default false;
}
