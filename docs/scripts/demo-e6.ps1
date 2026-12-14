param(
    [string]$Origin = 'http://127.0.0.1:8080',
    [string]$TechnicianEmail,
    [string]$AdministratorEmail,
    [switch]$ShowHistory
)

$ErrorActionPreference = 'Stop'
$api = $Origin.TrimEnd('/') + '/api/v1'
if (![uri]::new($api).IsLoopback) { throw 'Use somente uma aplicação local descartável.' }

function Get-DemoPassword($Variable, $PromptText) {
    $password = [Environment]::GetEnvironmentVariable($Variable)
    if (!$password) { return Read-Host $PromptText -MaskInput }
    return $password
}

function Register-DemoRequester($Email, $Password) {
    $csrf = Invoke-RestMethod "$api/auth/csrf" -SessionVariable session
    $body = @{ displayName = 'Solicitante fictício E6'; email = $Email; password = $Password } | ConvertTo-Json
    Invoke-RestMethod "$api/auth/register" -Method Post -WebSession $session `
        -Headers @{ ($csrf.headerName) = $csrf.token } -ContentType 'application/json' -Body $body `
        -StatusCodeVariable statusCode | Out-Null
    if ($statusCode -ne 201) { throw 'Esperado HTTP 201 no cadastro.' }
}

function Connect-WorkflowDemo($Email, $Password) {
    $csrf = Invoke-RestMethod "$api/auth/csrf" -SessionVariable session
    Invoke-RestMethod "$api/auth/login" -Method Post -WebSession $session `
        -Headers @{ ($csrf.headerName) = $csrf.token } -ContentType 'application/x-www-form-urlencoded' `
        -Body @{ email = $Email; password = $Password } -StatusCodeVariable statusCode | Out-Null
    if ($statusCode -ne 204) { throw 'Esperado HTTP 204 no login.' }
    return $session
}

function Invoke-DemoChange($Session, $Path, $Body, $ExpectedStatus) {
    $csrf = Invoke-RestMethod "$api/auth/csrf" -WebSession $Session
    $response = Invoke-RestMethod "$api/$Path" -Method Post -WebSession $Session `
        -Headers @{ ($csrf.headerName) = $csrf.token } -ContentType 'application/json' -Body $Body `
        -SkipHttpErrorCheck -StatusCodeVariable statusCode
    if ($statusCode -ne $ExpectedStatus) { throw "Esperado HTTP $ExpectedStatus, recebido HTTP $statusCode." }
    return $response
}

if (!$TechnicianEmail) { $TechnicianEmail = Read-Host 'E-mail fictício do técnico' }
if (!$AdministratorEmail) { $AdministratorEmail = Read-Host 'E-mail fictício do administrador' }
$tag = 'E6-' + [Guid]::NewGuid().ToString('N').Substring(0, 10)
$email = "$tag@example.invalid"
$requesterPassword = [Guid]::NewGuid().ToString('N')
try {
    Register-DemoRequester $email $requesterPassword
    $owner = Connect-WorkflowDemo $email $requesterPassword
} finally {
    Remove-Variable requesterPassword -ErrorAction SilentlyContinue
}
$technician = Connect-WorkflowDemo $TechnicianEmail (Get-DemoPassword 'SERVICEDESK_DEMO_TECHNICIAN_PASSWORD' 'Senha do técnico')
$admin = Connect-WorkflowDemo $AdministratorEmail (Get-DemoPassword 'SERVICEDESK_DEMO_ADMIN_PASSWORD' 'Senha do administrador')
$categories = Invoke-RestMethod "$api/categories" -WebSession $owner -StatusCodeVariable categoriesStatus
$category = ($categories | Where-Object slug -eq 'acesso').id
if ($categoriesStatus -ne 200 -or !$category) { throw 'Categoria de acesso ausente.' }
$body = @{ title = "Falha de acesso $tag"; description = 'Chamado fictício para demonstrar o atendimento completo.';
    priority = 'HIGH'; categoryId = $category } | ConvertTo-Json
$opened = Invoke-DemoChange $owner 'tickets' $body 201
$ticketId = $opened.id
$path = "tickets/$ticketId"
$assigned = Invoke-DemoChange $technician "$path/assignments" '{}' 200
$resolved = Invoke-DemoChange $technician "$path/transitions" '{"targetStatus":"RESOLVED"}' 200
$seen = Invoke-RestMethod "$api/$path" -WebSession $owner -StatusCodeVariable detailStatus
$closed = Invoke-DemoChange $owner "$path/transitions" '{"targetStatus":"CLOSED"}' 200
$conflict = Invoke-DemoChange $owner "$path/transitions" '{"targetStatus":"CLOSED"}' 409
$adminDetail = Invoke-RestMethod "$api/$path" -WebSession $admin -StatusCodeVariable adminDetailStatus
$ownerHistory = Invoke-RestMethod "$api/$path/history" -WebSession $owner -StatusCodeVariable ownerHistoryStatus
$adminHistory = Invoke-RestMethod "$api/$path/history" -WebSession $admin -StatusCodeVariable adminHistoryStatus
$expected = 'CREATED,ASSIGNED,STATUS_CHANGED,STATUS_CHANGED'
if ($opened.status -ne 'OPEN' -or $assigned.status -ne 'IN_PROGRESS' -or $resolved.status -ne 'RESOLVED' -or
        $seen.status -ne 'RESOLVED' -or $detailStatus -ne 200 -or $closed.status -ne 'CLOSED' -or
        $assigned.assignee.id -ne $closed.assignee.id -or $conflict.code -ne 'TICKET_STATE_CONFLICT' -or
        $adminDetailStatus -ne 200 -or $adminDetail.status -ne 'CLOSED' -or $ownerHistoryStatus -ne 200 -or
        $adminHistoryStatus -ne 200 -or $ownerHistory.totalItems -ne 4 -or $adminHistory.totalItems -ne 4 -or
        ($ownerHistory.items.kind -join ',') -ne $expected -or
        (Compare-Object @($ownerHistory.items.id) @($adminHistory.items.id) -SyncWindow 0)) {
    throw 'Estados, visibilidade ou histórico fora do contrato.'
}
Write-Host 'Cadastro 201 | três logins 204 | categorias 200 | abertura 201 | atribuição 200'
Write-Host 'Resolução 200 | consulta do titular 200 e RESOLVED | encerramento 200 | repetição 409 TICKET_STATE_CONFLICT'
Write-Host 'Detalhe administrativo 200 e CLOSED | histórico 200 para titular e admin, quatro eventos'
Write-Host "ID fictício para conferir no PostgreSQL: $ticketId"
if ($ShowHistory) {
    Write-Host "GET /api/v1/$path/history"
    Write-Host ($adminHistory | ConvertTo-Json -Compress -Depth 6)
}
return $ticketId
