# Gestion de Béton — v12.4

Application de bureau (Tkinter) qui lit des photos de bons de livraison de béton
avec l'API Google Gemini (clé gratuite AI Studio) et exporte un classeur Excel.
Palette : bleu nuit et sarcelle de la charte de référence.

## Installation
1. Python 3.10 ou plus récent, avec Tkinter.
2. `pip install -r requirements.txt`
   (le script installe aussi les modules manquants au premier lancement)
3. Clé API gratuite : https://aistudio.google.com/apikey (bouton « Gérer les clés » dans le bandeau supérieur)

## Lancement
    python gestion_de_beton_v12_4.py

## Fichiers créés automatiquement (dossier de travail)
- `config_extracteur.json` : clés API, paramètres de pompe, TVA, tolérance et grille tarifaire.
- `derniere_session_bons.json` : sauvegarde automatique de la session (bons, paiements).

Ces fichiers contiennent des données personnelles et des clés : ne pas les partager.

Apparence : bouton « ☾ Mode sombre » / « ☀ Mode clair » dans le bandeau. Le choix est mémorisé dans config_extracteur.json.
