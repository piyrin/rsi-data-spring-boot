param(
    [string] $JavaHome = $(if ($env:JAVA_HOME) { $env:JAVA_HOME } else { 'D:\IntelliJ-IDEA\jbr' }),
    [string] $H2Jar,
    [ValidateRange(1, 65535)] [int] $Port = 30845
)

$ErrorActionPreference = 'Stop'
$root = $env:COURSE_DYNAMIC_ROOT
if (!$root) { $root = Join-Path (Split-Path -Parent $PSScriptRoot) 'dr-spider-baseline' }
if (!$H2Jar) { $H2Jar = Join-Path $root '.local/task2-rsi-data/spring-boot/runtime/h2-1.4.199.jar' }

$java = Join-Path $JavaHome 'bin/java.exe'
$target = Join-Path $PSScriptRoot 'core-starter/target'
$jar = Join-Path $target 'core-starter-1.0.0-executable.jar'
if (!(Test-Path -LiteralPath $java -PathType Leaf)) { throw "Java not found: $java. Set JAVA_HOME or -JavaHome." }
if (!(Test-Path -LiteralPath $jar -PathType Leaf)) { throw "Backend jar not found: $jar. Package core-starter first." }
if (!(Test-Path -LiteralPath $H2Jar -PathType Leaf)) { throw "H2 not found: $H2Jar. Set -H2Jar." }

$h2 = (Resolve-Path -LiteralPath $H2Jar).ProviderPath
$config = ([Uri](Join-Path $PSScriptRoot 'application-task3.yaml')).AbsoluteUri
$temp = (New-Item -ItemType Directory -Force -Path (Join-Path $target 'task3-tmp')).FullName

Push-Location -LiteralPath $PSScriptRoot
try {
    & $java '--add-opens=java.base/java.lang=ALL-UNNAMED' "-Dloader.path=$h2" "-Djava.io.tmpdir=$temp" `
        '-Dfile.encoding=UTF-8' -cp $jar org.springframework.boot.loader.PropertiesLauncher `
        '--spring.profiles.active=dev' "--spring.config.location=$config" "--server.port=$Port"
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
