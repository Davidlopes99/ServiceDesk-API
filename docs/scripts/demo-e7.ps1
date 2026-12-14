param(
    [string]$Origin = 'http://127.0.0.1:8080',
    [string]$TechnicianEmail,
    [string]$OtherTechnicianEmail,
    [switch]$ShowHistory
)

$ErrorActionPreference = 'Stop'
$api = $Origin.TrimEnd('/') + '/api/v1'
if (![uri]::new($api).IsLoopback) { throw 'Use somente uma aplicação local descartável.' }

function Connect-CommentDemo($Email, $Password, $DisplayName) {
    $csrf = Invoke-RestMethod "$api/auth/csrf" -SessionVariable session
    $headers = @{ ($csrf.headerName) = $csrf.token }
    if ($DisplayName) {
        $registration = @{ displayName = $DisplayName; email = $Email; password = $Password } | ConvertTo-Json
        Invoke-RestMethod "$api/auth/register" -Method Post -WebSession $session -Headers $headers `
            -ContentType 'application/json' -Body $registration -StatusCodeVariable statusCode | Out-Null
        if ($statusCode -ne 201) { throw 'Cadastro fora do contrato.' }
    }
    Invoke-RestMethod "$api/auth/login" -Method Post -WebSession $session -Headers $headers `
        -ContentType 'application/x-www-form-urlencoded' -Body @{ email = $Email; password = $Password } `
        -StatusCodeVariable statusCode | Out-Null
    if ($statusCode -ne 204) { throw 'Login fora do contrato.' }
    return $session
}

function Get-DemoPassword($Variable, $PromptText) {
    $password = [Environment]::GetEnvironmentVariable($Variable)
    if (!$password) { return Read-Host $PromptText -MaskInput }
    return $password
}

function Invoke-DemoPost($Session, $Path, $Body, $ExpectedStatus) {
    $csrf = Invoke-RestMethod "$api/auth/csrf" -WebSession $Session
    $response = Invoke-RestMethod "$api/$Path" -Method Post -WebSession $Session `
        -Headers @{ ($csrf.headerName) = $csrf.token } -ContentType 'application/json' -Body $Body `
        -SkipHttpErrorCheck -StatusCodeVariable code
    if ($code -ne $ExpectedStatus) { throw "Esperado HTTP $ExpectedStatus, recebido HTTP $code." }
    return $response
}

if (!$TechnicianEmail) { $TechnicianEmail = Read-Host 'E-mail fictício do técnico responsável' }
if (!$OtherTechnicianEmail) { $OtherTechnicianEmail = Read-Host 'E-mail fictício do outro técnico' }
if ($TechnicianEmail -eq $OtherTechnicianEmail) { throw 'Use dois técnicos distintos.' }
$tag = 'E7-' + [Guid]::NewGuid().ToString('N').Substring(0, 10)
$owner = Connect-CommentDemo "$tag-owner@example.invalid" ([Guid]::NewGuid().ToString('N')) 'Solicitante fictício E7'
$outsider = Connect-CommentDemo "$tag-other@example.invalid" ([Guid]::NewGuid().ToString('N')) 'Outro solicitante fictício'
$technician = Connect-CommentDemo $TechnicianEmail (Get-DemoPassword 'SERVICEDESK_DEMO_TECHNICIAN_PASSWORD' 'Senha do técnico responsável')
$otherTechnician = Connect-CommentDemo $OtherTechnicianEmail (Get-DemoPassword 'SERVICEDESK_DEMO_OTHER_TECHNICIAN_PASSWORD' 'Senha do outro técnico')
$category = ((Invoke-RestMethod "$api/categories" -WebSession $owner) | Where-Object slug -eq 'acesso').id
if (!$category) { throw 'Categoria de acesso ausente.' }
$body = @{ title = "Falha de acesso $tag"; description = 'Chamado fictício para conferir comentários e histórico.';
    priority = 'HIGH'; categoryId = $category } | ConvertTo-Json
$opened = Invoke-DemoPost $owner 'tickets' $body 201
$ticketId = $opened.id
$path = "tickets/$ticketId"
$first = Invoke-DemoPost $owner "$path/comments" '{"body":"O acesso falha após o login."}' 201
$assigned = Invoke-DemoPost $technician "$path/assignments" '{}' 200
$second = Invoke-DemoPost $technician "$path/comments" '{"body":"Estou verificando a configuração."}' 201
$before = Invoke-RestMethod "$api/$path/comments" -WebSession $technician -StatusCodeVariable beforeStatus
$resolved = Invoke-DemoPost $technician "$path/transitions" '{"targetStatus":"RESOLVED"}' 200
$last = Invoke-DemoPost $owner "$path/comments" '{"body":"Confirmei que o acesso voltou."}' 201
$closed = Invoke-DemoPost $owner "$path/transitions" '{"targetStatus":"CLOSED"}' 200
$denied = Invoke-DemoPost $owner "$path/comments" '{"body":"Proibido após fechar."}' 409
$comments = Invoke-RestMethod "$api/$path/comments" -WebSession $owner -StatusCodeVariable commentsStatus
$history = Invoke-RestMethod "$api/$path/history" -WebSession $owner -StatusCodeVariable historyStatus
$commentIds = @($first.id, $second.id, $last.id)
$events = @($history.items | Where-Object kind -eq 'COMMENT_ADDED')
if ($opened.status -ne 'OPEN' -or $assigned.status -ne 'IN_PROGRESS' -or $resolved.status -ne 'RESOLVED' -or
        $closed.status -ne 'CLOSED' -or $denied.code -ne 'TICKET_STATE_CONFLICT' -or $beforeStatus -ne 200 -or
        $before.totalItems -ne 2 -or $commentsStatus -ne 200 -or $comments.totalItems -ne 3 -or
        $historyStatus -ne 200 -or $history.totalItems -ne 7 -or $events.Count -ne 3 -or
        (Compare-Object $commentIds @($comments.items.id) -SyncWindow 0) -or
        (Compare-Object $commentIds @($events.commentId) -SyncWindow 0)) {
    throw 'Fluxo ou histórico fora do contrato.'
}
foreach ($session in @($outsider, $otherTechnician)) {
    $hidden = Invoke-RestMethod "$api/$path/comments" -WebSession $session -SkipHttpErrorCheck -StatusCodeVariable hiddenStatus
    if ($hiddenStatus -ne 404 -or $hidden.code -ne 'NOT_FOUND') { throw 'Comentários visíveis indevidamente.' }
}
Write-Host 'Dois cadastros 201 | quatro logins 204 | abertura 201 | atribuição 200 | resolução 200 | encerramento 200'
Write-Host 'Três comentários 201 | leitura 200 | tentativa em CLOSED 409 | outro solicitante e outro técnico 404'
Write-Host 'Histórico 200 | sete eventos | três referências COMMENT_ADDED conferidas'
Write-Host "ID fictício para conferir no PostgreSQL: $ticketId"
if ($ShowHistory) {
    Write-Host "GET /api/v1/$path/history"
    Write-Host ($history | ConvertTo-Json -Compress -Depth 6)
}
return $ticketId
