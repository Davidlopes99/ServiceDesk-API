param(
    [string]$Origin = 'http://127.0.0.1:8080',
    [string]$TechnicianEmail,
    [string]$AdministratorEmail,
    [switch]$ShowSample
)

$ErrorActionPreference = 'Stop'
$api = $Origin.TrimEnd('/') + '/api/v1'
if ([uri]::new($api).IsLoopback -ne $true) { throw 'Use somente uma aplicação local descartável.' }

function Connect-DemoAccount($Email, $Password, $DisplayName) {
    $csrf = Invoke-RestMethod "$api/auth/csrf" -SessionVariable browser
    $headers = @{ ($csrf.headerName) = $csrf.token }
    if ($DisplayName) {
        $body = @{ displayName = $DisplayName; email = $Email; password = $Password } | ConvertTo-Json
        Invoke-RestMethod "$api/auth/register" -Method Post -WebSession $browser -Headers $headers `
            -ContentType 'application/json' -Body $body -StatusCodeVariable registered | Out-Null
        if ($registered -ne 201) { throw 'Cadastro fora do contrato.' }
    }
    Invoke-RestMethod "$api/auth/login" -Method Post -WebSession $browser -Headers $headers `
        -ContentType 'application/x-www-form-urlencoded' -Body @{ email = $Email; password = $Password } `
        -StatusCodeVariable loggedIn | Out-Null
    if ($loggedIn -ne 204) { throw 'Login fora do contrato.' }
    return $browser
}

function Add-DemoTicket($Browser, $Title, $Priority, $CategoryId) {
    $csrf = Invoke-RestMethod "$api/auth/csrf" -WebSession $Browser
    $body = @{ title = $Title; description = 'Descrição fictícia do roteiro E4.';
        priority = $Priority; categoryId = $CategoryId } | ConvertTo-Json
    $ticket = Invoke-RestMethod "$api/tickets" -Method Post -WebSession $Browser `
        -Headers @{ ($csrf.headerName) = $csrf.token } -ContentType 'application/json' `
        -Body $body -StatusCodeVariable created
    if ($created -ne 201 -or $ticket.status -ne 'OPEN' -or $null -ne $ticket.assignee) {
        throw 'Abertura fora do contrato.'
    }
    return $ticket.id
}

function Get-DemoPage($Browser, $Filters) {
    $result = Invoke-RestMethod "$api/tickets`?$Filters" -WebSession $Browser -StatusCodeVariable queried
    if ($queried -ne 200) { throw 'Listagem fora do contrato.' }
    return $result
}

if (!$TechnicianEmail) { $TechnicianEmail = Read-Host 'E-mail fictício do técnico já provisionado' }
if (!$AdministratorEmail) { $AdministratorEmail = Read-Host 'E-mail fictício do administrador já provisionado' }
$technicianPassword = $env:SERVICEDESK_DEMO_TECHNICIAN_PASSWORD
$administratorPassword = $env:SERVICEDESK_DEMO_ADMIN_PASSWORD
if (!$technicianPassword) { $technicianPassword = Read-Host 'Senha do técnico' -MaskInput }
if (!$administratorPassword) { $administratorPassword = Read-Host 'Senha do administrador' -MaskInput }

$tag = 'E4-' + [Guid]::NewGuid().ToString('N').Substring(0, 10)
try {
    $owner = Connect-DemoAccount "$tag-owner@example.invalid" ([Guid]::NewGuid().ToString('N')) 'Solicitante A'
    $other = Connect-DemoAccount "$tag-other@example.invalid" ([Guid]::NewGuid().ToString('N')) 'Solicitante B'
    $technician = Connect-DemoAccount $TechnicianEmail $technicianPassword
    $administrator = Connect-DemoAccount $AdministratorEmail $administratorPassword
    $categories = Invoke-RestMethod "$api/categories" -WebSession $owner
    $category = ($categories | Where-Object slug -eq 'acesso').id
    if (!$category) { throw 'Categoria de acesso ausente.' }
    $ownerIds = @(
        Add-DemoTicket $owner "Falha de login $tag" 'HIGH' $category
        Add-DemoTicket $owner "Dúvida de acesso $tag" 'LOW' $category
        Add-DemoTicket $owner "Falha de login recorrente $tag" 'HIGH' $category
    )
    $otherId = Add-DemoTicket $other "Falha de login $tag" 'HIGH' $category
    $first = Get-DemoPage $owner "q=$tag&size=2&page=0"
    $second = Get-DemoPage $owner "q=$tag&size=2&page=1"
    $high = Get-DemoPage $owner "q=$tag&priority=HIGH"
    $otherPage = Get-DemoPage $other "q=$tag"
    $queue = Get-DemoPage $technician "q=$tag&status=OPEN"
    $all = Get-DemoPage $administrator "q=$tag"
    $pagedIds = @($first.items.id) + @($second.items.id)
    if ($first.totalItems -ne 3 -or $first.totalPages -ne 2 -or $second.totalItems -ne 3 -or
            $first.items.Count -ne 2 -or $second.items.Count -ne 1 -or (Compare-Object $ownerIds $pagedIds) -or
            $high.totalItems -ne 2 -or $otherPage.totalItems -ne 1 -or $otherPage.items[0].id -ne $otherId -or
            $queue.totalItems -ne 4 -or $all.totalItems -ne 4) {
        throw 'Resultados de visibilidade, filtros ou paginação fora do esperado.'
    }
    "Login HTTP 204 em quatro sessões | listagem HTTP 200 | solicitante A $($first.totalItems) | solicitante B $($otherPage.totalItems) | técnico $($queue.totalItems) | administrador $($all.totalItems)"
    "GET /api/v1/tickets?q=$tag&size=2&page=0 | página 0 $($first.items.Count) itens | página 1 $($second.items.Count) | prioridade HIGH $($high.totalItems)"
    if ($ShowSample) {
        "GET /api/v1/tickets?q=$tag&size=2&page=1"
        $second | ConvertTo-Json -Depth 5 -Compress
    }
} finally {
    Remove-Variable technicianPassword,administratorPassword -ErrorAction SilentlyContinue
}
