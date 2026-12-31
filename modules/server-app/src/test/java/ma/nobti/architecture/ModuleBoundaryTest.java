package ma.nobti.architecture;

import org.springframework.transaction.event.TransactionPhase;
import java.util.List;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.scheduling.annotation.Async;
import org.springframework.jdbc.core.JdbcTemplate;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Architecture guardrails for the modular monolith.
 *
 * <p>Macro shape: vertical feature modules under {@code ma.nobti.<module>}.
 * Micro shape: each module is a hexagon ({@code domain} → {@code application} → {@code infra},
 * with {@code interfaces} on the outside).
 *
 * <p>Rules are non-negotiable for new code. Existing violations are frozen (see
 * {@code src/test/resources/archunit_store}) so the build fails only when someone introduces a
 * new violation; fixing a violation removes it from the store.
 *
 * <p>Uses the programmatic ArchUnit API (not the JUnit engine) so it runs in the normal Surefire
 * test lifecycle.
 */
class ModuleBoundaryTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages("ma.nobti");

    /** Feature modules that the shared kernel must never depend on. */
    private static final String[] FEATURE_MODULES = {
            "ma.nobti.identity..",
            "ma.nobti.user..",
            "ma.nobti.provider..",
            "ma.nobti.queue..",
            "ma.nobti.booking..",
            "ma.nobti.payment..",
            "ma.nobti.subscription..",
            "ma.nobti.loyalty..",
            "ma.nobti.referral..",
            "ma.nobti.promotion..",
            "ma.nobti.packagegift..",
            "ma.nobti.qa..",
            "ma.nobti.media..",
            "ma.nobti.reminder..",
            "ma.nobti.announcement..",
            "ma.nobti.badge..",
            "ma.nobti.providernetwork..",
            "ma.nobti.employee..",
            "ma.nobti.groupqueue..",
            "ma.nobti.statement..",
            "ma.nobti.analytics..",
            "ma.nobti.admin..",
            "ma.nobti.activity..",
            "ma.nobti.assist..",
    };

    /**
     * The shared kernel is the bottom of the dependency graph: it may only use itself and
     * platform-level configuration. Anything else means the "kernel" is leaking into features.
     */
    private static final ArchRule KERNEL_HAS_NO_FEATURE_DEPENDENCIES = noClasses()
            .that().resideInAPackage("ma.nobti.shared..")
            .should().dependOnClassesThat().resideInAnyPackage(FEATURE_MODULES);

    /** Domain logic must not know about persistence or HTTP adapters. */
    private static final ArchRule DOMAIN_DOES_NOT_DEPEND_ON_ADAPTERS = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("..infra..", "..interfaces..");

    /** The domain is plain Java. Only the JPA annotations and the paging types of Spring are accepted. */
    private static final ArchRule DOMAIN_DOES_NOT_DEPEND_ON_FRAMEWORKS = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat(JavaClass.Predicates.resideInAnyPackage(
                    "org.springframework..", "jakarta.servlet..")
                    .and(JavaClass.Predicates.resideOutsideOfPackage("org.springframework.data.domain..")));

    /** Dependencies point inwards. The page of results in the shared kernel is used everywhere. */
    private static final ArchRule DOMAIN_DOES_NOT_DEPEND_ON_APPLICATION = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat(JavaClass.Predicates.resideInAPackage("..application..")
                    .and(JavaClass.Predicates.resideOutsideOfPackage("ma.nobti.shared..")));

    /** Use cases go through ports; they must not reach into JPA repositories or gateways. */
    private static final ArchRule APPLICATION_DOES_NOT_DEPEND_ON_INFRA = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage("..infra..");

    /** Use cases do not know HTTP or WebSockets; they use ports and the exceptions of the shared kernel. */
    private static final ArchRule APPLICATION_DOES_NOT_DEPEND_ON_WEB = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.web..",
                    "org.springframework.http..", "org.springframework.messaging..", "jakarta.servlet..");

    /** Controllers talk to application services, not to adapters. */
    private static final ArchRule INTERFACES_DO_NOT_DEPEND_ON_INFRA = noClasses()
            .that().resideInAPackage("..interfaces..")
            .should().dependOnClassesThat().resideInAnyPackage("..infra..");

    /**
     * The only cross-module surface is a module's ports, events, service interfaces and DTOs.
     * Implementation packages (application.service, infra, interfaces) must not leak.
     */
    private static final ArchRule MODULES_USE_ONLY_PUBLIC_API = classes()
            .that().resideInAPackage("ma.nobti..")
            .should(useOnlyPublicApiOfOtherModules());

    /**
     * A module may use another module's public contract, but never its JPA entities. This is the
     * rule that makes a later extraction (or SaaS replacement) possible.
     */
    private static final ArchRule MODULES_DO_NOT_SHARE_PERSISTENCE_ENTITIES = classes()
            .that().resideInAPackage("ma.nobti..")
            .should(notDependOnOtherModulesEntities());

    @Test
    void kernelHasNoFeatureDependencies() {
        KERNEL_HAS_NO_FEATURE_DEPENDENCIES.check(CLASSES);
    }

    /**
     * After a commit the old transaction still looks open, so a write that joins it is lost without an
     * error. Such listeners need REQUIRES_NEW, or another thread.
     */
    @Test
    void afterCommitListenersWriteInTheirOwnTransaction() {
        assertThat(lostWrites(CLASSES)).isEmpty();
    }

    @Test
    void lostWritesAreFound() {
        assertThat(lostWrites(new ClassFileImporter().importClasses(LosesItsWrite.class))).hasSize(1);
    }

    private static List<String> lostWrites(JavaClasses classes) {
        return classes.stream()
                .filter(c -> c.getMethods().stream().anyMatch(ModuleBoundaryTest::joinsTheFinishedTransaction))
                .flatMap(c -> c.getMethodCallsFromSelf().stream())
                .filter(call -> call.getTargetOwner().getSimpleName().matches(".*Repository|JdbcTemplate|EntityManager")
                        && call.getName().matches("(save|delete|insert|update|upsert|add|persist|merge|remove).*"))
                .map(Object::toString)
                .toList();
    }

    private static boolean joinsTheFinishedTransaction(JavaMethod method) {
        return method.tryGetAnnotationOfType(TransactionalEventListener.class)
                        .filter(listener -> listener.phase() != TransactionPhase.BEFORE_COMMIT).isPresent()
                && !method.isAnnotatedWith(Async.class)
                && method.tryGetAnnotationOfType(Transactional.class)
                        .filter(t -> t.propagation() == Propagation.REQUIRES_NEW).isEmpty();
    }

    static class LosesItsWrite {
        private JdbcTemplate jdbc;

        @TransactionalEventListener
        void on(String event) {
            jdbc.update(event);
        }
    }

    /**
     * Modules must form a DAG before they can be extracted into build modules or services.
     * There are no known cycles: this is a hard gate. Introduce a port or a domain event instead.
     */
    @Test
    void modulesAreFreeOfCycles() {
        assertThat(currentCyclePairs())
                .as("Module dependency cycles detected. Break them with a consumer-owned port or a domain event.")
                .isEmpty();
    }

    private static Set<String> currentCyclePairs() {
        Map<String, Set<String>> graph = new HashMap<>();
        for (JavaClass javaClass : CLASSES) {
            String from = moduleOf(javaClass.getPackageName());
            if (from == null) {
                continue;
            }
            for (var dependency : javaClass.getDirectDependenciesFromSelf()) {
                String to = moduleOf(dependency.getTargetClass().getPackageName());
                if (to != null && !to.equals(from)) {
                    graph.computeIfAbsent(from, key -> new HashSet<>()).add(to);
                }
            }
        }

        Set<String> pairs = new TreeSet<>();
        for (Map.Entry<String, Set<String>> entry : graph.entrySet()) {
            for (String target : entry.getValue()) {
                if (entry.getKey().compareTo(target) < 0 && reachable(graph, target, entry.getKey())) {
                    pairs.add(entry.getKey() + "<->" + target);
                }
            }
        }
        return pairs;
    }

    private static boolean reachable(Map<String, Set<String>> graph, String start, String target) {
        ArrayDeque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            if (current.equals(target)) {
                return true;
            }
            for (String next : graph.getOrDefault(current, Set.of())) {
                if (seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return false;
    }

    @Test
    void domainDoesNotDependOnAdapters() {
        DOMAIN_DOES_NOT_DEPEND_ON_ADAPTERS.check(CLASSES);
    }

    @Test
    void domainDoesNotDependOnFrameworks() {
        DOMAIN_DOES_NOT_DEPEND_ON_FRAMEWORKS.check(CLASSES);
    }

    @Test
    void domainDoesNotDependOnApplication() {
        DOMAIN_DOES_NOT_DEPEND_ON_APPLICATION.check(CLASSES);
    }

    @Test
    void applicationDoesNotDependOnInfra() {
        APPLICATION_DOES_NOT_DEPEND_ON_INFRA.check(CLASSES);
    }

    @Test
    void applicationDoesNotDependOnWeb() {
        APPLICATION_DOES_NOT_DEPEND_ON_WEB.check(CLASSES);
    }

    @Test
    void interfacesDoNotDependOnInfra() {
        INTERFACES_DO_NOT_DEPEND_ON_INFRA.check(CLASSES);
    }

    /** Only what handles money may know the payment module: the provider module gives it the prices. */
    @Test
    void fewModulesKnowPayments() {
        noClasses()
                .that().resideOutsideOfPackages("ma.nobti.payment..", "ma.nobti.provider..", "ma.nobti.app..")
                .should().dependOnClassesThat().resideInAPackage("ma.nobti.payment..")
                .check(CLASSES);
    }

    @Test
    void modulesUseOnlyPublicApi() {
        MODULES_USE_ONLY_PUBLIC_API.check(CLASSES);
    }

    @Test
    void modulesDoNotSharePersistenceEntities() {
        MODULES_DO_NOT_SHARE_PERSISTENCE_ENTITIES.check(CLASSES);
    }

    private static ArchCondition<JavaClass> useOnlyPublicApiOfOtherModules() {
        return new ArchCondition<>("only depend on another module's public API") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                String sourceModule = moduleOf(item.getPackageName());
                if (sourceModule == null || PLATFORM_MODULES.contains(sourceModule)) {
                    return;
                }
                for (var dependency : item.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass();
                    String targetPackage = target.getPackageName();
                    String targetModule = moduleOf(targetPackage);
                    if (targetModule == null || targetModule.equals(sourceModule)
                            || PLATFORM_MODULES.contains(targetModule)) {
                        continue;
                    }
                    String prefix = "ma.nobti." + targetModule + ".";
                    String subPackage = targetPackage.startsWith(prefix)
                            ? targetPackage.substring(prefix.length()) : targetPackage;
                    boolean publicApi = subPackage.startsWith("domain.port")
                            || subPackage.startsWith("domain.event")
                            || subPackage.startsWith("application.dto");
                    if (!publicApi) {
                        events.add(SimpleConditionEvent.violated(item,
                                item.getName() + " uses " + targetPackage + "." + target.getSimpleName()));
                    }
                }
            }
        };
    }

    private static final Set<String> PLATFORM_MODULES = Set.of("app", "shared", "config");

    private static ArchCondition<JavaClass> notDependOnOtherModulesEntities() {
        return new ArchCondition<>("not depend on another module's domain model") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                String sourceModule = moduleOf(item.getPackageName());
                if (sourceModule == null) {
                    return;
                }
                Set<String> reportedTargets = new HashSet<>();
                for (var dependency : item.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass();
                    String targetPackage = target.getPackageName();
                    String targetModule = moduleOf(targetPackage);
                    if (targetModule == null || targetModule.equals(sourceModule)) {
                        continue;
                    }
                    // The composition root wires every module together by design, and the shared
                    // kernel's vocabulary (UserStatus, Money, ...) is intentionally cross-module.
                    if ("app".equals(sourceModule) || "shared".equals(targetModule)) {
                        continue;
                    }
                    if (targetPackage.startsWith("ma.nobti." + targetModule + ".domain.model")
                            && reportedTargets.add(target.getName())) {
                        events.add(SimpleConditionEvent.violated(item,
                                item.getName() + " depends on " + target.getName()));
                    }
                }
            }
        };
    }

    private static String moduleOf(String packageName) {
        if (!packageName.startsWith("ma.nobti.")) {
            return null;
        }
        String[] parts = packageName.split("\\.");
        return parts.length >= 3 ? parts[2] : null;
    }
}
