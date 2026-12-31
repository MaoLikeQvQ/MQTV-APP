package com.fongmi.gradle

import org.gradle.api.Project
import org.gradle.api.tasks.Delete

class AbiApkPackaging {

    private static final Map<String, String> ABI_PAIRS = ['arm64-v8a': 'armeabi-v7a', 'armeabi-v7a': 'arm64-v8a'].asImmutable()

    static void configure(Project project, Object apkArtifact) {
        def android = project.extensions.getByName('android')
        def components = project.extensions.getByName('androidComponents')
        configureAbis(android)
        def cleanExport = project.tasks.register('cleanReleaseApkExport', Delete) {
            delete project.fileTree(project.rootProject.file('Release/apk')) { include '**/*.apk' }
        }
        components.onVariants(components.selector().withBuildType('debug')) { variant ->
            // Debug probes install one ABI at a time.
            variant.outputs.findAll { it.filters.empty }.each { it.enabled.set(false) }
            configureFinalizer(project, android, components, variant, apkArtifact)
        }
        components.onVariants(components.selector().withBuildType('release')) { variant ->
            def device = configureOutputFileNames(variant)
            configureFinalizer(project, android, components, variant, apkArtifact)
            configureReleaseExport(project, variant, device, cleanExport)
        }
    }

    static String otherAbi(String abi) {
        return ABI_PAIRS[abi]
    }

    private static void configureAbis(def android) {
        android.splits.abi {
            enable = true
            reset()
            include(*ABI_PAIRS.keySet().toList())
            universalApk = true
        }
    }

    private static String configureOutputFileNames(def variant) {
        def flavors = variant.productFlavors.collectEntries { [(it.first): it.second] }
        def device = flavors['device'] ?: 'device'
        variant.outputs.each { output ->
            def abi = output.filters.find { it.filterType.name() == 'ABI' }?.identifier ?: 'universal'
            output.outputFileName.set(output.versionName.map { version -> "MQTV-${version}-${abi}.apk" })
        }
        return device
    }

    private static void configureFinalizer(Project project, def android, def components, def variant, Object apkArtifact) {
        def windows = System.getProperty('os.name').toLowerCase(Locale.ROOT).contains('windows')
        def buildToolsDir = components.sdkComponents.sdkDirectory.get().dir("build-tools/${android.buildToolsVersion}").asFile
        def signingConfig = android.signingConfigs.release
        def finalizeTask = project.tasks.register("finalize${variant.name.capitalize()}Apks", FinalizeApksTask) { task ->
            task.zipalignFile.set(new File(buildToolsDir, windows ? 'zipalign.exe' : 'zipalign'))
            task.apksignerJar.set(new File(buildToolsDir, 'lib/apksigner.jar'))
            task.javaExecutable.set(new File(System.getProperty('java.home'), windows ? 'bin/java.exe' : 'bin/java'))
            task.signingStoreFile.set(signingConfig.storeFile)
            task.keyAlias.set(signingConfig.keyAlias)
            task.storePassword.set(signingConfig.storePassword)
            task.keyPassword.set(signingConfig.keyPassword)
        }
        def request = variant.artifacts.use(finalizeTask)
                .wiredWithDirectories({ task -> task.inputDirectory }, { task -> task.outputDirectory })
                .toTransformMany(apkArtifact)
        finalizeTask.configure { task ->
            task.transformationRequest.set(request)
        }
    }

    private static void configureReleaseExport(Project project, def variant, String device, def cleanExport) {
        def taskName = "assemble${variant.name.capitalize()}"
        def apkDirectory = project.layout.buildDirectory.dir("outputs/apk/${device}/release").get().asFile
        def universal = variant.outputs.find { it.filters.empty }
        // Phone and Tablet share the responsive touch application.
        def labels = device == 'mobile' ? ['Phone', 'Tablet'] : ['TV']
        project.tasks.matching { it.name == taskName }.configureEach {
            dependsOn cleanExport
            doLast {
                def apk = new File(apkDirectory, universal.outputFileName.get())
                if (!apk.isFile()) throw new org.gradle.api.GradleException("Missing release APK: ${apk}")
                labels.each { label ->
                    project.copy {
                        from apk
                        into project.rootProject.file('Release/apk')
                        rename { "MQTV-${label}-${universal.versionName.get()}.apk" }
                    }
                }
            }
        }
    }
}
