param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$GradleArgs
)

$output = & .\gradlew.bat --quiet --console=plain @GradleArgs 2>&1 | ForEach-Object { "$_" }
$exitCode = $LASTEXITCODE

if ($exitCode -eq 0) {
    $summary = $output | Where-Object {
        $_ -match 'BUILD SUCCESSFUL|Gradle \d|\d+ tests? completed|passed|skipped'
    } | Select-Object -First 14
    if ($summary) {
        $summary | ForEach-Object { Write-Output $_ }
    }
    if (-not ($summary -match 'BUILD SUCCESSFUL') -and -not ($GradleArgs -contains '--version')) {
        Write-Output 'BUILD SUCCESSFUL'
    }
    exit 0
}

$errors = $output | Where-Object {
    $_ -match '^e:\s|FAILURE:|FAILED|Assertion|Expected:|Actual:|Exception'
} | Select-Object -First 60

if ($errors) {
    $errors | ForEach-Object { Write-Output $_ }
} else {
    $output | Select-Object -Last 30 | ForEach-Object { Write-Output $_ }
}

exit $exitCode
