package com.fongmi.gradle

import org.gradle.api.Project
import org.gradle.api.GradleException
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
            doFirst {
                def nodeBin = findNodeBin(project)
                def windows = System.getProperty('os.name').toLowerCase(Locale.ROOT).contains('windows')
                def npm = new File(nodeBin, windows ? 'npm.cmd' : 'npm').absolutePath
                environment 'PATH', nodeBin.absolutePath + File.pathSeparator + (System.getenv('PATH') ?: '')
                if (windows) commandLine 'cmd', '/c', npm, 'run', 'build'
                else commandLine npm, 'run', 'build'
            }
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

    private static File findNodeBin(Project project) {
        def windows = System.getProperty('os.name').toLowerCase(Locale.ROOT).contains('windows')
        def nodeName = windows ? 'node.exe' : 'node'
        def npmName = windows ? 'npm.cmd' : 'npm'
        def configured = project.providers.gradleProperty('webUiNodeBin').orNull
        if (configured) {
            def bin = project.file(configured)
            if (new File(bin, nodeName).isFile() && new File(bin, npmName).isFile()) return bin
            throw new GradleException("webUiNodeBin must point to a directory containing ${nodeName} and ${npmName}: ${bin}")
        }

        def candidates = (System.getenv('PATH') ?: '').split(File.pathSeparator).findAll { it }.collect { new File(it) }
        if (System.getenv('NVM_BIN')) candidates.add(new File(System.getenv('NVM_BIN')))
        // macOS GUI apps do not inherit the shell's nvm initialization.
        def nvmDir = new File(System.getenv('NVM_DIR') ?: new File(System.getProperty('user.home'), '.nvm').absolutePath)
        def versions = new File(nvmDir, 'versions/node').listFiles()?.findAll { it.name ==~ /v\d+\.\d+\.\d+/ } ?: []
        versions.sort { a, b ->
            def av = a.name.substring(1).tokenize('.').collect { it.toInteger() }
            def bv = b.name.substring(1).tokenize('.').collect { it.toInteger() }
            (bv[0] <=> av[0]) ?: (bv[1] <=> av[1]) ?: (bv[2] <=> av[2])
        }
        candidates.addAll(versions.collect { new File(it, 'bin') })
        candidates.addAll(['/opt/homebrew/bin', '/usr/local/bin'].collect { new File(it) })
        def bin = candidates.find { new File(it, nodeName).isFile() && new File(it, npmName).isFile() }
        if (bin) return bin
        throw new GradleException('Web UI build requires Node.js >= 22.12 and npm. Install them or set webUiNodeBin in ~/.gradle/gradle.properties to their bin directory.')
    }
}
