#!/usr/bin/env bash
# Çalışan sistemin duman testi: LLM gerektirmez. CI, docker compose ile açılan sisteme karşı koşar.
#   DEMO_USER_PASSWORD=... scripts/smoke-test.sh [web adresi] [sunucu adresi]
set -euo pipefail
web=${1:-http://localhost:3000}
server=${2:-http://localhost:8080}
: "${DEMO_USER_PASSWORD:?DEMO_USER_PASSWORD tanımlanmalı}"

expect() { # açıklama, beklenen durum kodu, curl argümanları
  local name=$1 want=$2 got
  shift 2
  got=$(curl -s -o /dev/null -w '%{http_code}' "$@" || true)
  if [ "$got" != "$want" ]; then echo "HATA  $name: beklenen $want, gelen $got"; exit 1; fi
  echo "tamam $name ($got)"
}

login() {
  curl -sf "$web/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"$DEMO_USER_PASSWORD\"}" | sed -E 's/.*"accessToken":"([^"]+)".*/\1/'
}

expect 'web ana sayfa' 200 "$web/"
expect 'web istemci yönlendirmesi' 200 "$web/plans"
expect "token'sız REST" 401 "$web/api/orders"
expect "token'sız MCP" 401 -X POST "$server/mcp" -H 'Content-Type: application/json' -d '{}'
expect "token'sız sohbet (asistana ulaşıyor)" 401 -X POST "$web/api/chat" -H 'Content-Type: application/json' -d '{"message":"selam"}'

manager=$(login mudur)
customer=$(login musteri1)
expect 'müdür siparişleri görür' 200 "$web/api/orders" -H "Authorization: Bearer $manager"
expect 'müşteri denetim kaydını göremez' 403 "$web/api/audit" -H "Authorization: Bearer $customer"

mcp() {
  curl -sf -X POST "$server/mcp" -H "Authorization: Bearer $manager" -H 'Content-Type: application/json' \
    -H 'Accept: application/json, text/event-stream' "$@"
}
session=$(mcp -D - -o /dev/null -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"smoke","version":"1"}}}' \
  | tr -d '\r' | sed -nE 's/^mcp-session-id: (.*)$/\1/Ip')
mcp -o /dev/null -H "Mcp-Session-Id: $session" -d '{"jsonrpc":"2.0","method":"notifications/initialized"}'

# \u0130 = İ (Windows'ta curl argümanındaki Türkçe harf bozulmasın).
# Plan önerisi OR-Tools'un native kütüphanesini de çalıştırır.
tomorrow=$(TZ=Europe/Istanbul date -d tomorrow +%F)
plan=$(mcp -H "Mcp-Session-Id: $session" -d "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"propose_shipment_plan\",\"arguments\":{\"cities\":[\"\\u0130zmir\"],\"deliveryDate\":\"$tomorrow\"}}}")
if ! grep -q 'PENDING_APPROVAL' <<<"$plan"; then echo "HATA  MCP plan önerisi: $plan"; exit 1; fi
echo 'tamam MCP plan önerisi (OR-Tools), onay bekliyor'
echo 'Duman testi başarılı.'
