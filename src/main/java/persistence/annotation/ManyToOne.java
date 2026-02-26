package persistence.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ManyToOne {
    /**
     * Fetch 전략 (기본값: EAGER)
     * 이번 미션에서는 LAZY만 구현
     */
    FetchType fetch() default FetchType.EAGER;

    /**
     * Cascade 타입 (선택)
     */
    CascadeType[] cascade() default {};
}
