"""
Moteur de calcul et d'export de la version web.

Les fonctions de calcul, d'export Excel et d'extraction IA viennent de
gestion_de_beton_v12_4.py (la version bureau livrée). Elles sont rattachées
ici à un objet sans fenêtre : les résultats sont identiques à la version bureau.
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import gestion_de_beton_v12_4 as core  # noqa: E402

Cls = core.ExtracteurBonsProApp

# Méthodes reprises telles quelles de la version bureau
METHODES_REUTILISEES = [
    "parse_float",
    "total_paye",
    "calculer_recap_mensuel",
    "construire_dataframes_lot",
    "calculer_ecarts",
    "recalculer_quantites_individuelles",
    "styles_export",
    "_entete",
    "_largeurs",
    "ecrire_feuille_detail",
    "ecrire_feuille_recap",
    "ecrire_feuille_consommation",
    "ecrire_feuille_mensuelle",
    "ecrire_feuille_paiements",
    "ecrire_feuille_alertes",
    "nettoyer_nom_onglet",
    "nettoyer_nom_fichier",
    "extraire_num_camion",
    "preparer_image_optimisee",
    "analyser_avec_gemini",
    "trouver_modele_disponible",
]


class Moteur:
    def __init__(self):
        self.grille_tarifs = core.normaliser_grille({})
        self.resultats = []
        self.paiements = []
        self.params = {
            "pompe_active": True,
            "forfait": 20000.0,
            "seuil": 40.0,
            "prix_sup": 500.0,
            "tva_pct": 19.0,
            "tolerance": 5.0,
        }
        self.modele_actif = core.MODELES_GRATUITS[0]

    # Attributs et méthodes d'interface attendus par le code repris
    def lire_parametres(self):
        return dict(self.params)

    def lire_tolerance(self):
        return max(0.0, float(self.params.get("tolerance") or 0))

    def recalculer(self):
        self.recalculer_quantites_individuelles()

    def ligne_depuis_extraction(self, chemin, data):
        """Construit la ligne de bon à partir de la réponse IA (logique de la version bureau)."""
        return Cls._ligne_depuis_extraction(self, chemin, data)

    def ligne_erreur_extraction(self, chemin, erreur):
        return Cls._ligne_erreur_extraction(self, chemin, erreur)


for _nom in METHODES_REUTILISEES:
    setattr(Moteur, _nom, Cls.__dict__[_nom])  # conserve les staticmethod tels quels
