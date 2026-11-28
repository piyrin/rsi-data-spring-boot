param(
    [Parameter(Mandatory)] [string] $H2Jar,
    [string] $Java = 'java.exe',
    [ValidateRange(1024,65535)] [int] $Port = 30845
)

$ErrorActionPreference = 'Stop'
$target = Join-Path $PSScriptRoot 'core-starter/target'
$jar = Join-Path $target 'core-starter-1.0.0-executable.jar'
$classes = Join-Path $target 'classes'
if (!(Test-Path -LiteralPath $jar -PathType Leaf)) { throw 'Build core-starter with Maven before starting.' }
$h2 = (Resolve-Path -LiteralPath $H2Jar).ProviderPath
$temp = Join-Path $target 'task2-tmp'
$null = New-Item -ItemType Directory -Force -Path $temp
$config = ([Uri](Join-Path $PSScriptRoot 'application-task2.yaml')).AbsoluteUri
& $Java "-Dloader.path=$classes,$h2" "-Djava.io.tmpdir=$temp" '-Dfile.encoding=UTF-8' -cp $jar `
    org.springframework.boot.loader.PropertiesLauncher '--spring.profiles.active=dev' `
    "--spring.config.location=$config" "--server.port=$Port"
exit $LASTEXITCODE
