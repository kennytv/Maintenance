dependencies {
    implementation(projects.maintenanceCoreProxy)
    implementation(libs.bstatsVelocity)
    compileOnly(libs.velocity)
    annotationProcessor(libs.velocity)
    testImplementation(libs.velocity)
    testImplementation(libs.adventureApi)
    testImplementation(libs.adventureTextMinimessage)
    testImplementation(libs.adventureTextSerializerPlain)
    testImplementation(libs.adventureTextSerializerLegacy)
}
