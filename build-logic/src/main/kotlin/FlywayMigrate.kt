import org.flywaydb.core.Flyway
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/** Our own task type: updates a database with the SQL files of [migrations]. */
@DisableCachingByDefault(because = "It changes a database")
abstract class FlywayMigrate : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val migrations: DirectoryProperty

    @get:Input
    abstract val url: Property<String>

    @get:Input
    abstract val user: Property<String>

    @get:Internal // not an input, so Gradle does not store it
    abstract val password: Property<String>

    @TaskAction
    fun migrate() {
        val result = Flyway.configure(javaClass.classLoader)
            .dataSource(url.get(), user.get(), password.get())
            .locations("filesystem:${migrations.get().asFile}")
            .baselineOnMigrate(true)
            .load()
            .migrate()
        logger.lifecycle("${result.migrationsExecuted} migrations applied")
    }
}
