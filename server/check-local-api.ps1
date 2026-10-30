param([ValidateRange(1024,65535)][int]$Port=18080, [long]$PoiId=4784)
$ErrorActionPreference = 'Stop'
$base = "http://127.0.0.1:$Port"
function Invoke-LocalJson([string]$Method, [string]$Path, [string]$Token='') {
    $headers = @{}
    if ($Token) { $headers['Authorization'] = "Bearer $Token" }
    $response = Invoke-WebRequest -UseBasicParsing -Method $Method -Uri ($base+$Path) -Headers $headers -TimeoutSec 90
    return ([Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray()) | ConvertFrom-Json)
}
# A guest token is created only for this local verification. Never print it.
$guest = Invoke-LocalJson 'Post' '/api/v1/users/guest'
$token = $guest.data.accessToken
if (-not $token) { throw 'Guest authentication failed.' }
$weather = Invoke-LocalJson 'Get' '/api/v1/weather?lat=35.57&lng=126.86' $token
Write-Host 'Weather:'
if ($null -eq $weather.data) { Write-Host 'No fresh forecast available (or live-weather is disabled).' }
else { $weather.data | Select-Object condition,temperatureCelsius | Format-List }
$place = Invoke-LocalJson 'Get' "/api/v1/places/LOCAL_POI/$PoiId/enrichment" $token
Write-Host 'Place enrichment:'
[PSCustomObject]@{
    Name = $place.data.place.name
    NaverStatus = $place.data.naver.status
    NaverCategory = $place.data.naver.category
    TourStatus = $place.data.tour.status
    ImageStatus = $place.data.tour.imageStatus
    MenuImageStatus = $place.data.tour.menuImageStatus
    Photos = @($place.data.images).Count
    Menu = $place.data.tour.menu
} | Format-List
Write-Host 'Check finished. Existing place/weather rows were not changed. One guest account was created.'
