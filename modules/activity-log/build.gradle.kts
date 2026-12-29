plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":shared-kernel"))

    implementation(libs.parquet.floor) // Parquet files without Hadoop
}
