#!/usr/bin/env bash
BASE_URL="${GRAPH_URL:-http://localhost:8080}"

printf "%-8s %-6s %-12s %-12s %-10s\n" "Vertices" "Edges" "Time (ms)" "V/s" "E/s"
echo "----------------------------------------------------"

for size in "500,250" "1000,500" "2000,1000" "5000,2000"; do
    V="${size%,*}"; E="${size#*,}"
    curl -s -X DELETE "$BASE_URL/graph/perf" > /dev/null
    R=$(curl -s -X POST "$BASE_URL/graph/import?vertices=$V&edges=$E")
    MS=$(echo "$R"  | python3 -c "import sys,json; d=json.load(sys.stdin); print(d['elapsedMs'])")
    VS=$(echo "$R"  | python3 -c "import sys,json; d=json.load(sys.stdin); print(round(d['verticesPerSecond'],1))")
    ES=$(echo "$R"  | python3 -c "import sys,json; d=json.load(sys.stdin); print(round(d['edgesPerSecond'],1))")
    printf "%-8s %-6s %-12s %-12s %-10s\n" "$V" "$E" "$MS" "$VS" "$ES"
done
