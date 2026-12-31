package ma.nobti;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;
import org.quartz.Job;

import java.util.Set;
import java.util.TreeSet;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static org.assertj.core.api.Assertions.assertThat;

class ArchitectureTest {

    private static final JavaClasses IMPORTED_CLASSES =
            new ClassFileImporter()
                    .importPackages("ma.nobti");

    private static final String IDENTITY = "ma.nobti.identity..";
    private static final String USER = "ma.nobti.user..";
    private static final String QUEUE = "ma.nobti.queue..";
    private static final String PROVIDER = "ma.nobti.provider..";
    private static final String SHARED = "ma.nobti.shared..";

    private static final String DOMAIN = "..domain..";
    private static final String APPLICATION = "..application..";
    private static final String INFRA = "..infra..";
    private static final String INTERFACES = "..interfaces..";

    @Test
    void domain_should_not_depend_on_infra() {
        ArchRule rule = noClasses()
                .that().resideInAPackage(DOMAIN)
                .should().dependOnClassesThat().resideInAPackage(INFRA);

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void the_infra_package_has_one_name() {
        ArchRule rule = noClasses().should().resideInAPackage("..infrastructure..");

        rule.check(IMPORTED_CLASSES);
    }

    /** For example ma.nobti.queue.infra.persistence: a module, a layer, and at most one folder below it. */
    @Test
    void packages_are_not_deeply_nested() {
        Set<String> tooDeep = new TreeSet<>();
        IMPORTED_CLASSES.forEach(c -> {
            String[] parts = c.getPackageName().split("\\.");
            if (parts.length > 5 && Set.of("domain", "application", "infra", "interfaces").contains(parts[3])) {
                tooDeep.add(c.getPackageName());
            }
        });
        assertThat(tooDeep).isEmpty();
    }

    /** Quartz stores the names of these classes with the waiting jobs. Moving one needs a migration. */
    @Test
    void quartz_jobs_keep_their_names() {
        assertThat(IMPORTED_CLASSES.stream().filter(c -> c.isAssignableTo(Job.class)).map(JavaClass::getName))
                .containsExactly("ma.nobti.queue.infra.TurnReminderJob");
    }

    @Test
    void domain_should_not_depend_on_interfaces() {
        ArchRule rule = noClasses()
                .that().resideInAPackage(DOMAIN)
                .should().dependOnClassesThat().resideInAPackage(INTERFACES);

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void application_should_not_depend_on_interfaces() {
        ArchRule rule = noClasses()
                .that().resideInAPackage(APPLICATION)
                .should().dependOnClassesThat().resideInAPackage(INTERFACES);

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void identity_should_not_depend_on_user() {
        ArchRule rule = noClasses()
                .that().resideInAPackage(IDENTITY)
                .and().haveSimpleNameNotEndingWith("IntegrationTest")
                .and().haveSimpleNameNotEndingWith("AbstractIntegrationTest")
                .should().dependOnClassesThat().resideInAPackage(USER);

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void provider_domain_should_not_depend_on_identity_or_user() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("ma.nobti.provider.domain..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(IDENTITY, USER);

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void provider_application_should_not_depend_on_identity_or_user() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("ma.nobti.provider.application..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(IDENTITY, USER);

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void shared_domain_should_not_depend_on_any_module() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("ma.nobti.shared.domain..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(IDENTITY, USER, QUEUE, PROVIDER);

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void queue_domain_should_not_depend_on_provider_domain() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("ma.nobti.queue.domain..")
                .should().dependOnClassesThat().resideInAPackage("ma.nobti.provider.domain..");

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void entities_should_be_in_domain_package() {
        ArchRule rule = classes()
                .that().areAnnotatedWith(jakarta.persistence.Entity.class)
                .should().resideInAPackage(DOMAIN);

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void controllers_should_be_in_interfaces_package() {
        ArchRule rule = classes()
                .that().areAnnotatedWith(org.springframework.web.bind.annotation.RestController.class)
                .should().resideInAPackage(INTERFACES);

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void services_should_be_in_application_or_infra_package() {
        ArchRule rule = classes()
                .that().areAnnotatedWith(org.springframework.stereotype.Service.class)
                .and().resideOutsideOfPackage("ma.nobti.identity..")
                .and().resideOutsideOfPackage("ma.nobti.shared..")
                .should().resideInAnyPackage(APPLICATION, INFRA);

        rule.check(IMPORTED_CLASSES);
    }

    @Test
    void repositories_should_be_in_infra_package() {
        ArchRule rule = classes()
                .that().areAnnotatedWith(org.springframework.stereotype.Repository.class)
                .and().resideOutsideOfPackage("ma.nobti.identity..")
                .should().resideInAPackage(INFRA);

        rule.check(IMPORTED_CLASSES);
    }

    /** Their status and amounts only change through methods that keep the rules, such as cancel(). */
    @Test
    void important_entities_guard_their_state() {
        ArchRule rule = noMethods()
                .that().areDeclaredInClassesThat().haveNameMatching(
                        ".*\\.domain\\.model\\.(Appointment|PaymentTransaction|Payout|Provider)")
                .should().haveNameMatching("set(Status|Amount|Fee|NetAmount|RefundedAmount|Verified)");

        rule.check(IMPORTED_CLASSES);
    }
}
