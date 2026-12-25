package dev.iamkavindu.draftwell;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ArchitectureTests {

    private static final String BASE = "dev.iamkavindu.draftwell";

    /** Module -> modules it may depend on, from docs/ARCHITECTURE.md. */
    private static final Map<String, List<String>> ALLOWED = Map.of(
            "identity", List.of(),
            "media", List.of("identity"),
            "content", List.of("identity", "media"),
            "delivery", List.of("identity", "content"));

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages(BASE);

    @Test
    void moduleDependenciesMatchArchitectureTable() {
        ALLOWED.forEach((module, allowed) -> {
            String[] forbidden = ALLOWED.keySet().stream()
                    .filter(other -> !other.equals(module) && !allowed.contains(other))
                    .map(other -> BASE + "." + other + "..")
                    .toArray(String[]::new);
            if (forbidden.length == 0) {
                return;
            }
            noClasses()
                    .that()
                    .resideInAPackage(BASE + "." + module + "..")
                    .should()
                    .dependOnClassesThat(resideInAnyPackage(forbidden))
                    .as("module '%s' must only depend on %s".formatted(module, allowed))
                    .allowEmptyShould(true)
                    .check(CLASSES);
        });
    }

    @Test
    void noModuleUsesAnotherModulesInternalPackage() {
        ALLOWED.keySet()
                .forEach(module -> classes()
                        .that()
                        .resideInAPackage(BASE + "." + module + ".internal..")
                        .should()
                        .onlyBeAccessed()
                        .byClassesThat()
                        .resideInAPackage(BASE + "." + module + "..")
                        .as("'%s.internal' must only be used inside '%s'".formatted(module, module))
                        .allowEmptyShould(true)
                        .check(CLASSES));
    }

    @Test
    void noCyclesBetweenModules() {
        slices().matching(BASE + ".(*)..")
                .should()
                .beFreeOfCycles()
                .allowEmptyShould(true)
                .check(CLASSES);
    }
}
