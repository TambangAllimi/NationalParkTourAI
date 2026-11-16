param([int]$Port = 18080)
$ErrorActionPreference = 'Stop'
$base = "http://127.0.0.1:$Port"
function Call-Json([string]$Path, [hashtable]$Headers, [string]$Method = 'GET') {
    $response = Invoke-WebRequest -Uri ($base + $Path) -Method $Method -Headers $Headers -UseBasicParsing -TimeoutSec 30
    $text = [Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())
    $json = $text | ConvertFrom-Json
    if (-not $json.success) { throw 'The API returned a failure.' }
    return $json.data
}
Write-Output 'Creates one test guest. Existing journeys and imported place records are not edited.'
$guest = Call-Json '/api/v1/users/guest' @{} 'POST'
$headers = @{ Authorization = "Bearer $($guest.accessToken)" }
$page = Call-Json '/api/v1/places/map?region=JEONGEUP&size=2' $headers
if (@($page.items).Count -eq 0) { throw 'No mapped reference places found. Check the seeded database.' }
$poi = @($page.items)[0]
$detail = Call-Json "/api/v1/places/LOCAL_POI/$($poi.poiId)" $headers
$encoded = [Uri]::EscapeDataString('정읍 음식점')
$search = Call-Json "/api/v1/places/search?query=$encoded&display=3" $headers
[pscustomobject]@{
    MapRows = @($page.items).Count
    TotalMappedPlaces = $page.totalElements
    HasNextPage = $page.hasNext
    DetailName = $detail.name
    DetailCoordinatesAvailable = $detail.mapAvailable
    NaverStatus = $search.status
    NaverResults = @($search.items).Count
} | Format-List
$search.items | Select-Object name, category, address, roadAddress, link, lat, lng | Format-List
Write-Output 'Check finished. Guest access token was not printed.'
