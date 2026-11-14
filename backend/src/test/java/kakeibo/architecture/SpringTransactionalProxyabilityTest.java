package kakeibo.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Protects Spring's class-based transaction proxy boundary from final application beans. */
class SpringTransactionalProxyabilityTest {

    @Test
    void transactionalSpringBeansMustBeSubclassableForCglibProxies() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Component.class));

        List<String> finalTransactionalBeans =
                scanner.findCandidateComponents("kakeibo").stream()
                        .map(BeanDefinition::getBeanClassName)
                        .map(this::loadClass)
                        .filter(this::hasTransactionalContract)
                        .filter(type -> Modifier.isFinal(type.getModifiers()))
                        .map(Class::getName)
                        .sorted()
                        .toList();

        assertThat(finalTransactionalBeans)
                .as("Spring-managed transactional classes must remain proxyable")
                .isEmpty();
    }

    /** Loads the Spring bean class by name and fails the test with {@link AssertionError} if missing. */
    private Class<?> loadClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException exception) {
            throw new AssertionError("Unable to inspect Spring bean " + className, exception);
        }
    }

    /** Returns {@code true} if {@code type} or any of its declared methods carries {@link Transactional}. */
    private boolean hasTransactionalContract(Class<?> type) {
        return type.isAnnotationPresent(Transactional.class)
                || Arrays.stream(type.getDeclaredMethods())
                        .anyMatch(method -> method.isAnnotationPresent(Transactional.class));
    }
}
