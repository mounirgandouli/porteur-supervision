# Prochaines étapes (selon le cahier des charges)

1. Outbox transactionnelle pour les événements du parc et des commandes.
2. Notifications sortantes des alertes (e-mail, SMS) à partir du topic `alertes` ; acquittement nominatif (l'utilisateur est maintenant connu).
3. Mosquitto avec authentification et TLS ; Keycloak en mode production (HTTPS, base PostgreSQL) ; secrets hors du dépôt.
4. TimescaleDB pour l'historique, Flyway pour les migrations.
5. Commandes à distance : authentification MQTT par Porteur, file d'attente des commandes pour un Porteur momentanément hors ligne.
6. Service IA (FastAPI) : anomalies et prédiction d'autonomie.
7. Prometheus, Grafana, CI/CD GitHub Actions, Kubernetes.
