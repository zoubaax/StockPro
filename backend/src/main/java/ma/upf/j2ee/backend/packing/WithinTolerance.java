package ma.upf.j2ee.backend.packing;

import jakarta.validation.*;
import java.lang.annotation.*;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = WithinTolerance.Check.class)
public @interface WithinTolerance {
    String message() default "Measured weight differs by more than 5%.";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};

    @WithinTolerance
    record Weight(long expected, long measured) {}

    class Check implements ConstraintValidator<WithinTolerance, Weight> {
        @Override
        public boolean isValid(Weight weight, ConstraintValidatorContext context) {
            if (weight == null) return true;
            // Positive whole grams. Integer division avoids overflow and accepts exactly 5%.
            return weight.expected() > 0 && weight.measured() > 0
                    && Math.abs(weight.measured() - weight.expected()) <= weight.expected() / 20;
        }
    }
}
