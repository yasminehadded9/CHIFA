Ce dossier reçoit automatiquement chifaa_api_cert.pem, le certificat PUBLIC du serveur CHIFAA,
au premier lancement du serveur (docker compose up, ou npm run init-secrets dans server/).
L'application ne fait confiance qu'à ce certificat (épinglage). Il n'est pas commité :
chaque poste a le sien. Après sa création, recompilez l'application (Run).
