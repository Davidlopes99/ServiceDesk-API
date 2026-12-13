param(
    [string]$Origin = 'http://127.0.0.1:8080',
    [string]$TechnicianEmail,
    [string]$OtherTechnicianEmail,
    [string]$AdministratorEmail
)

$ErrorActionPreference = 'Stop'
$api = $Origin.TrimEnd('/') + '/api/v1'
if (![uri]::new($api).IsLoopback) { throw 'Use somente uma aplicação local descartável.' }

function Connect-AssignmentDemo($Email, $Password, [switch]$Register) {
    $csrf = Invoke-RestMethod "$api/auth/csrf" -SessionVariable session
    $headers = @{ ($csrf.headerName) = $csrf.token }
    if ($Register) {
        $body = @{ displayName = 'Solicitante fictício E5'; email = $Email; password = $Password } | ConvertTo-Json
        Invoke-RestMethod "$api/auth/register" -Method Post -WebSession $session -Headers $headers `
            -ContentType 'application/json' -Body $body -StatusCodeVariable status | Out-Null
        if ($status -ne 201) { throw 'Esperado HTTP 201 no cadastro.' }
    }
    Invoke-RestMethod "$api/auth/login" -Method Post -WebSession $session -Headers $headers `
        -ContentType 'application/x-www-form-urlencoded' -Body @{ email = $Email; password = $Password } `
        -StatusCodeVariable status | Out-Null
    if ($status -ne 204) { throw 'Esperado HTTP 204 no login.' }
    return $session
}

function Get-DemoPassword($Variable, $PromptText) {
    $password = [Environment]::GetEnvironmentVariable($Variable)
    if (!$password) { return Read-Host $PromptText -MaskInput }
    return $password
}

function Get-TicketDetail($Session, $ExpectedStatus) {
    $result = Invoke-RestMethod "$api/tickets/$ticketId" -WebSession $Session `
        -SkipHttpErrorCheck -StatusCodeVariable detailStatus
    if ($detailStatus -ne $ExpectedStatus) { throw "Consulta esperava HTTP $ExpectedStatus, recebeu $detailStatus." }
    return $result
}

if (!$TechnicianEmail) { $TechnicianEmail = Read-Host 'E-mail fictício do primeiro técnico' }
if (!$OtherTechnicianEmail) { $OtherTechnicianEmail = Read-Host 'E-mail fictício do segundo técnico' }
if (!$AdministratorEmail) { $AdministratorEmail = Read-Host 'E-mail fictício do administrador' }
if ($TechnicianEmail -eq $OtherTechnicianEmail) { throw 'Use dois técnicos distintos.' }

$tag = 'E5-' + [Guid]::NewGuid().ToString('N').Substring(0, 10)
$owner = Connect-AssignmentDemo "$tag@example.invalid" ([Guid]::NewGuid().ToString('N')) -Register
$technician = Connect-AssignmentDemo $TechnicianEmail (Get-DemoPassword 'SERVICEDESK_DEMO_TECHNICIAN_PASSWORD' 'Senha do primeiro técnico')
$other = Connect-AssignmentDemo $OtherTechnicianEmail (Get-DemoPassword 'SERVICEDESK_DEMO_OTHER_TECHNICIAN_PASSWORD' 'Senha do segundo técnico')
$admin = Connect-AssignmentDemo $AdministratorEmail (Get-DemoPassword 'SERVICEDESK_DEMO_ADMIN_PASSWORD' 'Senha do administrador')
$categories = Invoke-RestMethod "$api/categories" -WebSession $owner
$category = ($categories | Where-Object slug -eq 'acesso').id
if (!$category) { throw 'Categoria de acesso ausente.' }
$csrf = Invoke-RestMethod "$api/auth/csrf" -WebSession $owner
$body = @{ title = "Falha de acesso $tag"; description = 'Chamado fictício para demonstrar a atribuição.';
    priority = 'HIGH'; categoryId = $category } | ConvertTo-Json
$opened = Invoke-RestMethod "$api/tickets" -Method Post -WebSession $owner `
    -Headers @{ ($csrf.headerName) = $csrf.token } -ContentType 'application/json' -Body $body `
    -StatusCodeVariable openedStatus
$ticketId = $opened.id
if ($openedStatus -ne 201 -or $opened.status -ne 'OPEN' -or $null -ne $opened.assignee) { throw 'Abertura fora do contrato.' }

foreach ($session in @($technician, $other)) {
    $queue = Invoke-RestMethod "$api/tickets?q=$tag&status=OPEN" -WebSession $session
    if ($queue.totalItems -ne 1 -or $queue.items[0].id -ne $ticketId) { throw 'Chamado ausente da fila inicial.' }
}
$csrf = Invoke-RestMethod "$api/auth/csrf" -WebSession $technician
$assigned = Invoke-RestMethod "$api/tickets/$ticketId/assignments" -Method Post -WebSession $technician `
    -Headers @{ ($csrf.headerName) = $csrf.token } -ContentType 'application/json' -Body '{}' `
    -StatusCodeVariable assignedStatus
$me = Invoke-RestMethod "$api/auth/me" -WebSession $technician
if ($assignedStatus -ne 200 -or $assigned.status -ne 'IN_PROGRESS' -or $assigned.assignee.id -ne $me.id) {
    throw 'Atribuição fora do contrato.'
}
foreach ($session in @($technician, $owner, $admin)) {
    if ((Get-TicketDetail $session 200).assignee.id -ne $me.id) { throw 'Responsável inesperado no detalhe.' }
}
if ((Get-TicketDetail $other 404).code -ne 'NOT_FOUND') { throw 'Problem Details inesperado.' }
$hidden = Invoke-RestMethod "$api/tickets?q=$tag" -WebSession $other
if ($hidden.totalItems -ne 0) { throw 'Chamado indevidamente visível ao outro técnico.' }
Write-Host 'Cadastro 201 | quatro logins 204 | abertura 201 | fila 200 para os dois técnicos | atribuição 200 IN_PROGRESS'
Write-Host 'Detalhe 200 para responsável, solicitante e admin | outro técnico 404 no detalhe e total 0 na lista'
Write-Host "ID fictício para conferir no PostgreSQL: $ticketId"
return $ticketId
