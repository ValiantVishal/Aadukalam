$localMaven = "$env:USERPROFILE\.maven\apache-maven-3.9.9\bin\mvn.cmd"
if (Get-Command mvn -ErrorAction SilentlyContinue) {
    mvn $args
} elseif (Test-Path $localMaven) {
    & $localMaven $args
} else {
    $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
    & "$scriptDir\mvnw.cmd" $args
}
