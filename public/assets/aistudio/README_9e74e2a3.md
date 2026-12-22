# Gestionnaire de bons de livraison béton — version web

## Accès
Au premier lancement, l'application demande de créer un mot de passe (8 caractères minimum).
Il est stocké haché (PBKDF2) dans data/config_web.json. Après 5 échecs, l'accès est bloqué 60 s.
Le mot de passe se change dans Paramètres. Le bouton « Verrouiller l'accès » ferme la session.

## Clés API Gemini
Ajoutez une ou plusieurs clés gratuites dans Paramètres (https://aistudio.google.com/apikey).
- Chaque clé traite une image à la fois ; avec plusieurs clés, l'extraction est parallèle.
- En cas de quota atteint (erreur 429), la clé se met en pause 35 s puis la tâche reprend avec une clé libre.
- Les clés ne sont jamais renvoyées en entier au navigateur (seuls les 4 derniers caractères sont affichés).

## Lancer
    pip install -r requirements.txt
    uvicorn app:app --host 0.0.0.0 --port 8000
Puis ouvrir http://localhost:8000

## Contenu
- app.py : serveur FastAPI (bons, clés, paiements, grille, paramètres, export Excel, session, authentification)
- moteur.py : rattache les calculs et exports de gestion_de_beton_v12_4.py (même logique que la version bureau)
- gestion_de_beton_v12_4.py : moteur de calcul et d'export, et version bureau Tk
- static/verre.html : maquette fonctionnelle, page d'accueil `/` (et `/verre`), branchée sur la même API
- static/index.html : ancienne interface, accessible à `/classique` (grille tarifaire, paramètres de facturation)
- construire_fichier_unique.py : regénère `../Gestion_de_Beton.py`, le fichier unique qui contient tout le code
- static/logo.png : logo « BB » (Bon / Béton)
- data/ : session, configuration (clés API, mot de passe haché), uploads et exports créés à l'exécution

## Exports Excel
Detail_Global, Synthese_Globale, Consommation_Beton, Recap_Mensuel, Paiements, Alertes_Ecarts.
Le mode multi-onglets ajoute un Det_ et un Recap_ par projet.

## Limites
- L'extraction IA a été testée avec une IA simulée, pas contre l'API Gemini réelle ; les noms de modèles sont à vérifier.
- Les clés API sont stockées dans data/config_web.json sur le serveur : ne pas exposer ce serveur sans protection réseau.
