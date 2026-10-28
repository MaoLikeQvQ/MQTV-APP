package com.fongmi.gradle

import org.gradle.api.Project
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import javax.inject.Inject

abstract class ReactUiCopyAssets extends DefaultTask {
    @InputDirectory abstract DirectoryProperty getInputDirectory()
    @OutputDirectory abstract DirectoryProperty getOutputDirectory()
    @Inject abstract FileSystemOperations getFileSystemOperations()
    @TaskAction void copyAssets() {
        fileSystemOperations.sync {
            from(inputDirectory) { into 'webui' }
            into outputDirectory
        }
    }
}

class ReactUiAssets {
    static void configure(Project project) {
        def buildWeb = project.tasks.register('buildWebUiRelease', org.gradle.api.tasks.Exec) {
            workingDir project.rootProject.file('web-ui')
            commandLine 'npm', 'run', 'build'
            inputs.dir(project.rootProject.file('web-ui/src'))
            inputs.dir(project.rootProject.file('web-ui/public'))
            inputs.files(['package.json', 'package-lock.json', 'index.html', 'vite.config.ts', 'tsconfig.json'].collect {
                project.rootProject.file("web-ui/${it}")
            })
            outputs.dir(project.rootProject.file('web-ui/dist'))
        }
        def copyAssets = project.tasks.register('syncWebUiReleaseAssets', ReactUiCopyAssets) {
            dependsOn buildWeb
            inputDirectory.set(project.rootProject.layout.projectDirectory.dir('web-ui/dist'))
            outputDirectory.set(project.layout.buildDirectory.dir('generated/webUiReleaseAssets'))
        }
        def components = project.extensions.getByName('androidComponents')
        components.onVariants(components.selector().all()) { variant ->
            variant.sources.assets.addGeneratedSourceDirectory(copyAssets) { task -> task.outputDirectory }
        }
    }
}
