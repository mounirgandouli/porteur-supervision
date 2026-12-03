#!/bin/bash
# Fenêtre de mesure de 5 minutes sur la pile de charge (500 Porteurs). Écrit les échantillons sur la sortie standard.
export MSYS_NO_PATHCONV=1
P="docker exec porteur-charge-postgres-1 psql -U supervision -d supervision -tAc"
echo "debut_utc=$(date -u +%FT%TZ)"
j=$(curl -s -d "grant_type=password&client_id=supervision-frontend&username=operateur&password=demo" \
  http://localhost:8180/realms/tukhnanutha/protocol/openid-connect/token | python -c "import sys,json; print(json.load(sys.stdin)['access_token'])")
debut=$(date +%s)
n0=$($P "select count(*) from public.mesure")
echo "ech;t_s;mesures_total;mesures_par_s;lag_mesures_total;cpu_simulateur;cpu_telemetrie;cpu_alertes;cpu_rapports;cpu_ia;cpu_postgres;cpu_kafka;mem_total_mo"
prec=$n0; tprec=$debut
declare_pannee=0
for i in $(seq 1 10); do
  sleep 30
  t=$(date +%s); n=$($P "select count(*) from public.mesure")
  rate=$(python -c "print(round(($n-$prec)/($t-$tprec),1))")
  lag=$(docker exec porteur-charge-kafka-1 /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe --all-groups 2>/dev/null | awk '$3=="mesures" && $6 ~ /^[0-9]+$/ {s+=$6} END{print s+0}')
  st=$(docker stats --no-stream --format '{{.Name}} {{.CPUPerc}} {{.MemUsage}}')
  cpu() { echo "$st" | awk -v n="$1" '$1 ~ n {print $2}' | tr -d '%'; }
  mem=$(echo "$st" | awk '{u=$3; if (u ~ /GiB/) {sub(/GiB/,"",u); s+=u*1024} else {sub(/MiB/,"",u); s+=u}} END{printf "%d", s}')
  echo "$i;$((t-debut));$n;$rate;$lag;$(cpu simulator);$(cpu telemetry);$(cpu alert);$(cpu reporting);$(cpu ia-service);$(cpu postgres);$(cpu kafka-1);$mem"
  prec=$n; tprec=$t
  if [ $i -eq 4 ]; then
    # panne batterie forcée sur un Porteur qui émet : latence mesure -> alerte mesurée ensuite en base
    code=$($P "select code from public.porteur where statut='EN_SERVICE' order by code desc limit 1")
    echo "panne_forcee code=$code a=$(date -u +%FT%TZ)"
    curl -s -o /dev/null -w "POST /api/demo/pannes -> %{http_code}\n" -X POST http://localhost:8080/api/demo/pannes \
      -H "Authorization: Bearer $j" -H "Content-Type: application/json" \
      -d "{\"porteurCode\":\"$code\",\"panne\":\"BATTERIE\",\"dureeTicks\":60,\"severite\":\"CRITIQUE\"}"
    echo "$code" > "$(dirname "$0")/porteur_panne.txt"
  fi
done
echo "fin_utc=$(date -u +%FT%TZ)"
