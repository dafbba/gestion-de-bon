# Gestion de Béton — livraison

## Ce qu'il y a dans le dossier

| Élément | Pour quoi faire |
|---|---|
| `Gestion_de_Beton.py` | **L'application complète dans un seul fichier** : serveur, maquette du tableau de bord, calculs, exports Excel. C'est le fichier à lancer. |
| `1_Application_bureau_Tk/` | Application de bureau v12.4 (Tkinter), autonome. |
| `2_Application_web/` | Sources de la version web (`app.py`, `moteur.py`, interfaces) et `construire_fichier_unique.py`, qui régénère `Gestion_de_Beton.py`. |
| `3_Proposition_design/index.html` | La maquette de design. Elle est identique à celle servie par `Gestion_de_Beton.py` et ne fonctionne qu'avec le serveur. |

## Démarrage

Prérequis : Python 3.10 ou plus, avec tkinter (inclus dans l'installation standard de Python sous Windows).

```
pip install fastapi uvicorn httpx python-multipart pandas openpyxl pillow google-genai
python3 Gestion_de_Beton.py
```

Sous Windows : `py Gestion_de_Beton.py`.

Le navigateur s'ouvre sur http://localhost:8000.

- **Premier accès** : créez le mot de passe (8 caractères minimum).
- **Clé Gemini** : ajoutez-la dans le widget « Clés Gemini » avant d'importer des photos.
- **Options** : `--port 8080` pour un autre port, `--reseau` pour l'accès depuis les autres postes, `--sans-navigateur` pour ne pas ouvrir le navigateur.

Pages :
- `/` : la maquette fonctionnelle (bons, paiements, export, clés, tolérance).
- `/classique` : l'ancienne interface, avec la grille tarifaire et les paramètres de facturation.

Les données (mot de passe haché, clés, bons, paiements, exports) sont dans le dossier `data/` à côté du fichier. Sauvegardez ce dossier.

## Points à connaître

- Aucune clé API, aucun mot de passe et aucune donnée réelle ne sont inclus dans ce paquet.
- Extraction réelle : la clé a été vérifiée auprès de l'API, mais l'extraction sur vos photos reste à tester. Pendant nos essais, `gemini-3.8-flash` (premier modèle essayé) n'a pas répondu dans le délai de 60 s, alors que `gemini-3.5-flash-lite` a répondu.
- La colonne Ilot/Bloc existe dans l'export, mais elle n'est pas encore remplie à partir des bons.
- La grille tarifaire et les paramètres de facturation se modifient dans `/classique`. La maquette les affiche mais ne les modifie pas.
- `3_Proposition_design/index.html` ouvert directement depuis le disque n'enregistre rien : lancez `Gestion_de_Beton.py`.
