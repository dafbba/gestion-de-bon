import os
import sys
import json
import time
import re
import copy
import datetime
import subprocess
import threading
import queue
import webbrowser
from concurrent.futures import ThreadPoolExecutor, as_completed

MODULES_REQUIS = {
    "google": "google-genai",
    "PIL": "pillow",
    "pandas": "pandas",
    "openpyxl": "openpyxl",
}

manquants = []
for mod_import, mod_pip in MODULES_REQUIS.items():
    try:
        __import__(mod_import)
    except ImportError:
        manquants.append(mod_pip)

if manquants:
    subprocess.check_call([sys.executable, "-m", "pip", "install", *manquants])

import tkinter as tk
from tkinter import ttk, filedialog, messagebox, simpledialog
from PIL import Image, ImageOps, ImageEnhance
import pandas as pd
from openpyxl.styles import Font, PatternFill, Alignment, Border, Side
from openpyxl.utils import get_column_letter
from google import genai
from google.genai import types

VERSION = "v12.4"
CONFIG_FILE = "config_extracteur.json"
SESSION_AUTO_FILE = "derniere_session_bons.json"
PAUSE_GRATUITE_SEC = 6.5

MODELES_GRATUITS = [
    "gemini-3.8-flash",
    "gemini-3.5-flash-lite",
    "gemini-4-hydrogen",
]

# ----- Palettes « Budget Planner » : mode sombre (par défaut) et mode clair -----
PALETTES = {
    "sombre": {
        "FOND": "#1a1d33", "CARTE": "#262b47", "CARTE_ALT": "#303659", "CARTE_BORD": "#3b4170",
        "NAVY": "#2b3166", "NAVY_2": "#353d7a", "NAVY_3": "#434c90",
        "SARCELLE": "#6f78cc", "SARCELLE_FONCE": "#5a63b8", "SARCELLE_CLAIR": "#c5c9f2",
        "ROUGE": "#ff6b7a", "ALERTE": "#ff7d8c", "ALERTE_FOND": "#4a2a3d", "BANDE2": "#c5c9f2",
        "OK_TXT": "#7ee0a6", "OK_FOND": "#213f38", "ERR_FOND": "#4a4530",
        "SELECTION": "#3d4480", "SAISIE": "#1f2340", "LISTE": "#20243f", "LIGNE_DEFAUT": "#2c3154",
        "TXT": "#eef0fb", "TXT_MUT": "#a3aad8", "TXT_SUB": "#c9cde9", "TXT_DESACT": "#6a72a8",
        "SIGNATURE": "#7d85b8", "AVERTISSEMENT": "#ffc27a", "ACCENT_TXT": "#c5c9f2",
        "KPI1": "#2e3560", "KPI2": "#2a3058", "KPI3": "#262b47", "KPI4": "#3a2f52",
        "DONUT": ("#8c93e0", "#c5c9f2", "#ff7d8c", "#5a63b8", "#7ee0a6"),
    },
    "clair": {
        "FOND": "#e9ebf7", "CARTE": "#ffffff", "CARTE_ALT": "#e3e6f6", "CARTE_BORD": "#d3d7ec",
        "NAVY": "#3d4878", "NAVY_2": "#4a5590", "NAVY_3": "#5a66a3",
        "SARCELLE": "#3d4878", "SARCELLE_FONCE": "#2b3461", "SARCELLE_CLAIR": "#c9cdef",
        "ROUGE": "#e5484d", "ALERTE": "#d93a45", "ALERTE_FOND": "#fde3e6", "BANDE2": "#8a91d6",
        "OK_TXT": "#1f8a52", "OK_FOND": "#dff5e8", "ERR_FOND": "#fff4d6",
        "SELECTION": "#d9dcf5", "SAISIE": "#ffffff", "LISTE": "#ffffff", "LIGNE_DEFAUT": "#eef0fa",
        "TXT": "#1e2340", "TXT_MUT": "#6b7394", "TXT_SUB": "#4a5275", "TXT_DESACT": "#a4aacb",
        "SIGNATURE": "#8a91b3", "AVERTISSEMENT": "#b26a00", "ACCENT_TXT": "#3d4878",
        "KPI1": "#dfe3f7", "KPI2": "#e8ecfa", "KPI3": "#ffffff", "KPI4": "#f1e6f0",
        "DONUT": ("#3d4878", "#8a91d6", "#e5484d", "#c9cdef", "#1f8a52"),
    },
}


def appliquer_palette(mode):
    """Copie la palette choisie dans les constantes de couleur du module."""
    globals().update(PALETTES.get(mode, PALETTES["sombre"]))


globals().update(PALETTES["sombre"])

FOURNISSEUR_DEFAUT = "Non défini"
TARIF_DEFAUT = "Défaut"
DOSAGES = ["150", "200", "250", "300", "350", "400", "Autre"]
# Tarifs 150 et 200 à renseigner dans la grille; ne pas inventer un prix par défaut.
PU_DEFAUT = {"150": 0.0, "200": 0.0, "250": 9500.0, "300": 10500.0, "350": 11500.0, "400": 12500.0, "Autre": 11500.0}
MODES_PAIEMENT = ["Virement", "Chèque", "Espèces", "Effet", "Autre"]
STATUTS_ALERTE = ("SURLIVRAISON", "MANQUANT", "NON LIVRÉ")
CHAMPS_PARAM = [
    ("forfait_pompe", "entry_forfait"),
    ("seuil_pompe", "entry_seuil"),
    ("prix_sup_pompe", "entry_prix_sup"),
    ("tva_pct", "entry_tva"),
    ("tolerance_ecart_pct", "entry_tolerance"),
]

COLONNES = [
    "Fichier", "Date Livraison", "N° Bon (Camion N°)", "Chauffeur", "Immatriculation",
    "Heure Sortie", "Qté Demandée (m³)", "Qté Livrée Camion (m³)", "Qté Livrée Cumulée (m³)",
    "Écart (m³)", "Statut Écart", "Dosage (kg/m³)", "Fournisseur", "Client", "Projet",
]
COLONNES_DETAIL = COLONNES + ["PU Béton HT (DA/m³)", "Montant Béton HT (DA)"]
COLONNES_PAIEMENT = ["Date paiement", "Fournisseur", "Mois concerné", "Montant (DA)", "Mode", "Référence", "Note"]
COLONNES_MENSUEL = [
    "Mois", "Fournisseur", "Nb Bons", "m³ livrés", "Total HT (DA)", "TVA (DA)",
    "Total TTC (DA)", "Bons en écart", "Payé (DA)", "Solde (DA)",
]

PROMPT_EXTRACTION = """
Analyse cette photo de bon de livraison de béton prêt à l'emploi (ex: SARL HARIZI FOR, papier imprimante matricielle).
Lis attentivement toutes les informations suivantes et retourne UNIQUEMENT un objet JSON valide :

1. "date_livraison" : la date indiquée en haut à droite après "BBA LE :" ou "LE :" (format JJ/MM/AAAA, exemple: "01/12/2026").
2. "numero_bon_complet" : le texte complet du numéro du bon en haut (exemple: "11/2026 R : 03" ou "125/2026 R : 05").
3. "num_rotation_camion" : UNIQUEMENT le dernier nombre du numéro de bon qui représente le rang/nombre de camions arrivés sur le chantier ce jour-là y compris cette livraison (exemple : pour "11/2026 R : 03", extrais l'entier 3).
4. "chauffeur" : le nom et prénom du chauffeur indiqué sur le bon (après "CHAUFFEUR :" ou similaire).
5. "immatriculation" : le numéro d'immatriculation / matricule du camion toupie (exemple: "01234-319-34" ou "12345 119 34").
6. "heure_sortie" : l'heure de sortie / départ de la centrale indiquée sur le bon (format HH:MM, exemple: "10:35").
7. "quantite_demandee" : le nombre uniquement dans la colonne "QUANT DEMANDER" (première colonne de quantité du tableau, exemple : pour "04M3" ou "04M³", mets 4).
8. "quantite_livree_cumul" : le nombre uniquement dans la colonne "QUANT LIVRIE" / "QUANTITE LIVREE" qui représente le cumul livré jusqu'à ce bon dans la même journée (exemple : pour "22M3" ou "22M³", mets 22).
9. "dosage" : le dosage du béton sur la ligne remplie dans la colonne "DOSAGE" (exemple : 350, 400, 300, 250).
10. "client" : le nom du client (exemple: "BOUDACH") si lisible.
11. "projet" : la destination du projet (exemple: "130 LOJ") si lisible.
12. "fournisseur" : le nom du fournisseur / de la centrale à béton imprimé en haut du bon (exemple: "SARL HARIZI FOR") si lisible.

Si une valeur est vraiment illisible ou absente, mets null.
"""


# ==========================================================
# FONCTIONS UTILITAIRES (sans interface, testables seules)
# ==========================================================
def parse_nombre(val):
    if val is None or val == "":
        return 0.0
    try:
        clean = re.sub(r"[^\d.,]", "", str(val)).replace(",", ".")
        return float(clean) if clean else 0.0
    except ValueError:
        return 0.0


def normaliser_dosage(val):
    m = re.search(r"\d+", str(val or ""))
    return m.group(0) if m else ""


def date_iso(date_str):
    m = re.search(r"(\d{2})/(\d{2})/(\d{4})", str(date_str or ""))
    return f"{m.group(3)}-{m.group(2)}-{m.group(1)}" if m else ""


def mois_de_date(date_str):
    return date_iso(date_str)[:7]


def nom_col_tva(tva_pct):
    return f"TVA {tva_pct:g}% (DA)"


def fmt_da(v):
    return f"{v:,.2f}".replace(",", " ")


def normaliser_grille(raw):
    """Retourne {fournisseur: {dosage: prix HT DA/m³}} avec toujours une ligne « Défaut »."""
    grille = {}
    if isinstance(raw, dict):
        for nom, prix in raw.items():
            nom = str(nom).strip()
            if nom and isinstance(prix, dict):
                grille[nom] = {str(k): parse_nombre(v) for k, v in prix.items()}
    defaut = grille.setdefault(TARIF_DEFAUT, {})
    for dos in DOSAGES:
        defaut.setdefault(dos, PU_DEFAUT[dos])
    return grille


def prix_unitaire(grille, fournisseur, dosage):
    """Prix HT DA/m³ : ligne du fournisseur d'abord, puis ligne « Défaut » en repli."""
    dos = normaliser_dosage(dosage) or "Autre"
    f = str(fournisseur or "").strip().upper()
    noms = [n for n in grille if n != TARIF_DEFAUT]
    # 1) correspondance exacte (sans tenir compte de la casse)
    ordre = [n for n in noms if f and n.strip().upper() == f]
    # 2) sinon : le nom de la grille est contenu dans le nom du bon (ex. « HARIZI FOR » ⊂ « SARL HARIZI FOR »)
    if not ordre and f:
        ordre = [n for n in noms if len(n.strip()) >= 3 and n.strip().upper() in f]
    ordre.append(TARIF_DEFAUT)
    for cle in (dos, "Autre"):
        for nom in ordre:
            val = grille.get(nom, {}).get(cle)
            if val is not None and val != "":
                return float(val)
    return 0.0


def calculer_ecart(demande, livre, tolerance_pct):
    """Compare Demandé et Livré pour un bon. Retourne (écart m³, statut)."""
    dem = float(demande or 0)
    liv = float(livre or 0)
    if dem <= 0:
        return None, "—"
    ecart = round(liv - dem, 3)
    if liv <= 0:
        return ecart, "NON LIVRÉ"
    tol = dem * float(tolerance_pct or 0) / 100.0
    if ecart > tol + 1e-9:
        return ecart, "SURLIVRAISON"
    if ecart < -tol - 1e-9:
        return ecart, "MANQUANT"
    return ecart, "OK"


def est_en_alerte(ligne):
    return ligne.get("Statut Écart") in STATUTS_ALERTE


def normaliser_ligne(r):
    defauts = {"Fournisseur": FOURNISSEUR_DEFAUT, "Écart (m³)": None, "Statut Écart": "—"}
    for col in COLONNES:
        r.setdefault(col, defauts.get(col, ""))
    if not str(r.get("Fournisseur") or "").strip():
        r["Fournisseur"] = FOURNISSEUR_DEFAUT
    return r


def somme_col(df, col):
    return round(float(pd.to_numeric(df[col], errors="coerce").fillna(0).sum()), 3)


def lire_mode_config():
    """Mode mémorisé dans la configuration (sombre par défaut)."""
    try:
        with open(CONFIG_FILE, "r", encoding="utf-8") as f:
            mode = json.load(f).get("mode", "sombre")
        return mode if mode in PALETTES else "sombre"
    except Exception:
        return "sombre"


def _rrect(c, x1, y1, x2, y2, r, **kw):
    pts = [x1 + r, y1, x2 - r, y1, x2, y1, x2, y1 + r, x2, y2 - r, x2, y2,
           x2 - r, y2, x1 + r, y2, x1, y2, x1, y2 - r, x1, y1 + r, x1, y1]
    return c.create_polygon(pts, smooth=True, **kw)


class Carte(tk.Frame):
    """Carte à coins arrondis : le fond est dessiné sur un Canvas, le contenu se place par-dessus."""

    def __init__(self, parent, couleur=None, rayon=16):
        super().__init__(parent, bg=FOND)
        self._couleur = couleur
        self._rayon = rayon
        self._toile = tk.Canvas(self, bg=FOND, highlightthickness=0, bd=0)
        self._toile.place(x=0, y=0, relwidth=1, relheight=1)
        tk.Misc.lower(self._toile)  # place le fond tout en bas (Canvas.lower est surchargé)
        self._toile.bind("<Configure>", self._dessiner)

    def _dessiner(self, _e=None):
        c = self._toile
        c.delete("all")
        w, h = c.winfo_width(), c.winfo_height()
        if w < 8 or h < 8:
            return
        _rrect(c, 1, 1, w - 2, h - 2, self._rayon, fill=self._couleur or CARTE, outline=CARTE_BORD)

    def vider(self):
        for enfant in self.winfo_children():
            if enfant is not self._toile:
                enfant.destroy()


class ExtracteurBonsProApp(tk.Tk):
    def __init__(self):
        super().__init__()
        self.title(f"Gestion de Béton ({VERSION})")
        sw, sh = self.winfo_screenwidth(), self.winfo_screenheight()
        self.geometry(f"{min(1640, sw - 30)}x{min(980, sh - 70)}+10+10")
        self.minsize(1200, 660)
        self.configure(bg=FOND)

        self.dossier_selectionne = ""
        self.fichiers_images = []
        self.resultats = []
        self.resultats_affiches = []
        self.paiements = []
        self.grille_tarifs = normaliser_grille({})
        self.arret_demande = False
        self.modele_actif = MODELES_GRATUITS[0]
        self.api_keys = []
        self.api_fields = []
        self.api_page_active = False
        self.vue_courante = "param"
        self.vues_slot = {}
        self.mode = lire_mode_config()
        appliquer_palette(self.mode)

        self.creer_interface()
        self.charger_config()
        self.charger_session_auto()

    # ==========================================================
    # INTERFACE
    # ==========================================================
    # ==========================================================
    # CHARTE GRAPHIQUE (inspirée du tableau de bord « bleu-gris »)
    # ==========================================================
    def _appliquer_style(self):
        style = ttk.Style(self)
        try:
            style.theme_use("clam")
        except tk.TclError:
            pass
        style.configure(".", font=("Segoe UI", 10), background=CARTE, foreground=TXT)
        style.configure("TFrame", background=CARTE)
        style.configure("TLabel", background=CARTE, foreground=TXT)
        style.configure("Fond.TLabel", background=FOND, foreground=TXT)
        style.configure("Muet.TLabel", background=CARTE, foreground=TXT_MUT)
        style.configure("TCheckbutton", background=CARTE, foreground=TXT)
        style.map("TCheckbutton", background=[("active", CARTE)])
        style.configure("TButton", background=SARCELLE, foreground="white", borderwidth=0,
                        focusthickness=0, padding=(12, 7), font=("Segoe UI", 10, "bold"))
        style.map("TButton", background=[("active", SARCELLE_FONCE), ("disabled", TXT_DESACT)],
                  foreground=[("disabled", "white")])
        style.configure("Ghost.TButton", background=CARTE_ALT, foreground=TXT, font=("Segoe UI", 9, "bold"))
        style.map("Ghost.TButton", background=[("active", CARTE_BORD)])
        style.configure("TEntry", fieldbackground=SAISIE, foreground=TXT, insertcolor=TXT, bordercolor=CARTE_ALT, padding=4)
        style.configure("TCombobox", fieldbackground=SAISIE, background=SAISIE, foreground=TXT,
                        arrowcolor=TXT, bordercolor=CARTE_ALT, padding=3)
        style.map("TCombobox", fieldbackground=[("readonly", SAISIE)], foreground=[("readonly", TXT)])
        # Onglets « TAP » : onglet actif en rouge, comme sur la charte
        style.configure("TNotebook", background=CARTE, borderwidth=0)
        style.configure("TNotebook.Tab", background=CARTE_ALT, foreground=TXT_MUT, padding=(14, 6),
                        font=("Segoe UI", 9, "bold"), borderwidth=0)
        style.map("TNotebook.Tab", background=[("selected", SARCELLE)], foreground=[("selected", "white")])
        style.configure("Vertical.TScrollbar", background=SARCELLE, troughcolor=NAVY, arrowcolor=TXT,
                        bordercolor=FOND, lightcolor=CARTE_ALT, darkcolor=CARTE_ALT)
        style.configure("Horizontal.TScrollbar", background=SARCELLE, troughcolor=NAVY, arrowcolor=TXT,
                        bordercolor=FOND, lightcolor=CARTE_ALT, darkcolor=CARTE_ALT)
        style.configure("Treeview", background=LISTE, fieldbackground=SAISIE, foreground=TXT,
                        rowheight=24, borderwidth=0, font=("Segoe UI", 9))
        style.configure("Treeview.Heading", background=NAVY, foreground="white", relief="flat",
                        font=("Segoe UI", 9, "bold"), padding=(4, 5))
        style.map("Treeview.Heading", background=[("active", NAVY_2)])
        style.map("Treeview", background=[("selected", SELECTION)], foreground=[("selected", TXT)])
        style.configure("Horizontal.TProgressbar", troughcolor=CARTE_ALT, background=SARCELLE,
                        bordercolor=CARTE_ALT, lightcolor=SARCELLE, darkcolor=SARCELLE)

    def _carte(self, parent, titre):
        outer = Carte(parent)
        tk.Label(outer, text=titre, bg=CARTE, fg=TXT, font=("Segoe UI", 11, "bold")).pack(anchor="w", padx=14, pady=(10, 4))
        return outer

    def preparer_fenetre_attachee(self, win, largeur, hauteur, redimensionnable=False, fond=FOND):
        """Fenêtre enfant non modale, centrée sur l'application et harmonisée avec son thème."""
        win.configure(bg=fond)
        win.transient(self)
        win.resizable(redimensionnable, redimensionnable)
        self.update_idletasks()
        x = self.winfo_rootx() + max(0, (self.winfo_width() - largeur) // 2)
        y = self.winfo_rooty() + max(0, (self.winfo_height() - hauteur) // 2)
        win.geometry(f"{largeur}x{hauteur}+{x}+{y}")

    def _kpi(self, parent, titre, couleur):
        f = Carte(parent, couleur=couleur)
        tk.Label(f, text=titre, bg=couleur, fg=TXT, font=("Segoe UI", 10, "bold")).pack(anchor="w", padx=16, pady=(12, 0))
        val = tk.Label(f, text="0", bg=couleur, fg=TXT, font=("Segoe UI", 22, "bold"))
        val.pack(anchor="w", padx=16, pady=(4, 0))
        sub = tk.Label(f, text="", bg=couleur, fg=TXT_MUT, font=("Segoe UI", 9))
        sub.pack(anchor="w", padx=16, pady=(0, 12))
        return f, val, sub

    def rafraichir_donut(self):
        if not hasattr(self, "canvas_donut"):
            return
        cumul = {}
        for r in self.resultats:
            if r.get("N° Bon (Camion N°)") == "ERREUR":
                continue
            nom = str(r.get("Fournisseur") or "").strip() or FOURNISSEUR_DEFAUT
            cumul[nom] = cumul.get(nom, 0.0) + parse_nombre(r.get("Qté Livrée Camion (m³)"))
        total = sum(cumul.values())
        c = self.canvas_donut
        c.delete("all")
        for w in self.frame_legende.winfo_children():
            w.destroy()
        c.create_oval(6, 6, 78, 78, outline=CARTE_ALT, width=12)
        if total <= 0:
            c.create_text(42, 42, text="0", fill=TXT_MUT, font=("Segoe UI", 12, "bold"))
            tk.Label(self.frame_legende, text="Aucun camion livré", bg=CARTE, fg=TXT_MUT,
                     font=("Segoe UI", 9)).pack(anchor="w")
            return
        depart = 90.0
        items = sorted(cumul.items(), key=lambda kv: -kv[1])
        for i, (_nom, v) in enumerate(items):
            etendue = 360.0 * v / total
            if etendue > 0:
                c.create_arc(6, 6, 78, 78, start=depart, extent=-etendue, style="arc", width=12,
                             outline=DONUT[i % len(DONUT)])
            depart -= etendue
        c.create_text(42, 40, text=f"{total:.1f}", fill=TXT, font=("Segoe UI", 11, "bold"))
        c.create_text(42, 56, text="m³", fill=TXT_MUT, font=("Segoe UI", 8))
        for i, (nom, v) in enumerate(items[:4]):
            ligne = tk.Frame(self.frame_legende, bg=CARTE)
            ligne.pack(anchor="w", pady=1)
            tk.Label(ligne, text="●", bg=CARTE, fg=DONUT[i % len(DONUT)], font=("Segoe UI", 10)).pack(side="left")
            court = nom if len(nom) <= 11 else nom[:10] + "…"
            tk.Label(ligne, text=f"{court}  {100 * v / total:.0f} %", bg=CARTE, fg=TXT,
                     font=("Segoe UI", 9)).pack(side="left", padx=(4, 0))

    def basculer_mode(self):
        """Passe du mode sombre au mode clair (et inversement) en reconstruisant l'interface."""
        nouveau = "clair" if self.mode == "sombre" else "sombre"
        statut = self.lbl_statut.cget("text")
        dossier = self.lbl_dossier.cget("text")
        valeurs = {cle: getattr(self, attr).get() for cle, attr in CHAMPS_PARAM}
        pompe = bool(self.var_pompe_active.get())
        ajout = bool(self.var_ajouter_suite.get())
        progression = self.progress["value"]

        self.mode = nouveau
        appliquer_palette(nouveau)
        for w in self.winfo_children():
            w.destroy()
        self.vues_slot = {}
        self.vue_courante = "param"
        self.api_page_active = False
        self.creer_interface()

        for cle, attr in CHAMPS_PARAM:
            widget = getattr(self, attr)
            widget.delete(0, "end")
            widget.insert(0, valeurs[cle])
        self.var_pompe_active.set(pompe)
        self.var_ajouter_suite.set(ajout)
        self.lbl_dossier.config(text=dossier)
        self.progress.configure(value=progression)
        self.maj_resume_cles()
        self.maj_info_grille()
        self.rafraichir_vue_complete()
        self.lbl_statut.config(text=statut)
        self.sauvegarder_silencieux()

    def maj_kpis(self):
        if not hasattr(self, "kpi_bons"):
            return
        valides = [r for r in self.resultats if r.get("N° Bon (Camion N°)") != "ERREUR"]
        nb_err = len(self.resultats) - len(valides)
        vol = round(sum(parse_nombre(r.get("Qté Livrée Camion (m³)")) for r in valides), 2)
        _det, rec = self.construire_dataframes_lot(valides, self.lire_parametres())
        ttc = round(float(rec["Total TTC (DA)"].sum()), 2) if not rec.empty else 0.0
        solde = round(ttc - self.total_paye(), 2)
        alertes = sum(1 for r in self.resultats if est_en_alerte(r))

        self.kpi_bons.config(text=str(len(self.resultats)))
        self.kpi_bons_sub.config(text=f"{nb_err} erreur(s) de lecture")
        self.kpi_vol.config(text=f"{fmt_da(vol)} m³")
        self.kpi_vol_sub.config(text="Cumul des camions livrés")
        self.kpi_ttc.config(text=f"{fmt_da(ttc)} DA")
        self.kpi_ttc_sub.config(text=f"Solde à payer : {fmt_da(solde)} DA")
        self.kpi_ecarts.config(text=str(alertes))
        self.kpi_ecarts_sub.config(text=f"Tolérance ±{self.lire_tolerance():g} %")
        self.rafraichir_donut()

    def creer_interface(self):
        self.configure(bg=FOND)
        self._appliquer_style()

        # ---------- Bandeau supérieur : marque, ACTIONS, OUTILS, EXPORT ----------
        bandeau = tk.Frame(self, bg=NAVY)
        bandeau.pack(side="top", fill="x")

        ligne_marque = tk.Frame(bandeau, bg=NAVY)
        ligne_marque.pack(fill="x", padx=14, pady=(6, 2))
        losange = tk.Canvas(ligne_marque, width=36, height=32, bg=NAVY, highlightthickness=0)
        losange.pack(side="left")
        losange.create_polygon(18, 1, 35, 16, 18, 31, 1, 16, fill=SARCELLE, outline=BANDE2, width=2)
        losange.create_text(18, 16, text="BB", fill="white", font=("Segoe UI", 9, "bold"))
        tk.Label(ligne_marque, text="Gestion de Béton", bg=NAVY, fg="white",
                 font=("Segoe UI", 13, "bold")).pack(side="left", padx=(8, 0))
        tk.Label(ligne_marque, text=f"Bons de livraison → Excel   •   {VERSION}", bg=NAVY, fg=SARCELLE_CLAIR,
                 font=("Segoe UI", 9)).pack(side="left", padx=12)
        tk.Button(ligne_marque, text="Obtenir clé", command=lambda: webbrowser.open("https://aistudio.google.com/apikey"),
                  bg=NAVY_2, fg="white", activebackground=NAVY_3, activeforeground="white", relief="flat", bd=0,
                  padx=8, pady=2, font=("Segoe UI", 9), cursor="hand2").pack(side="right")
        tk.Button(ligne_marque, text=("☾ Mode sombre" if self.mode == "clair" else "☀ Mode clair"),
                  command=self.basculer_mode, bg=NAVY_2, fg="white", activebackground=NAVY_3,
                  activeforeground="white", relief="flat", bd=0, padx=8, pady=2,
                  font=("Segoe UI", 9), cursor="hand2").pack(side="right", padx=(0, 6))
        tk.Button(ligne_marque, text="🔑 Gérer les clés", command=self.ouvrir_gestion_cles,
                  bg=SARCELLE, fg="white", activebackground=SARCELLE_FONCE, activeforeground="white",
                  relief="flat", bd=0, padx=8, pady=2, font=("Segoe UI", 9, "bold"), cursor="hand2").pack(side="right", padx=6)
        self.lbl_api_resume = tk.Label(ligne_marque, text="Aucune clé configurée", bg=NAVY, fg=SARCELLE_CLAIR,
                                       font=("Segoe UI", 9))
        self.lbl_api_resume.pack(side="right", padx=8)

        ligne_groupes = tk.Frame(bandeau, bg=NAVY)
        ligne_groupes.pack(fill="x", padx=14, pady=(0, 6))

        def groupe(titre):
            f = tk.Frame(ligne_groupes, bg=NAVY)
            f.pack(side="left", anchor="n", padx=(0, 16))
            tk.Label(f, text=titre, bg=NAVY, fg=SARCELLE_CLAIR, font=("Segoe UI", 7, "bold"), anchor="w").pack(fill="x")
            rangee = tk.Frame(f, bg=NAVY)
            rangee.pack(fill="x", pady=(1, 0))
            return rangee

        def bouton(parent, texte, cmd, couleur=NAVY_2, actif=NAVY_3, fg="white", gras=False):
            b = tk.Button(parent, text=texte, command=cmd, bg=couleur, fg=fg, activebackground=actif,
                          activeforeground=fg, relief="flat", bd=0, padx=9, pady=3,
                          font=("Segoe UI", 9, "bold" if gras else "normal"), cursor="hand2")
            b.pack(side="left", padx=(0, 4))
            return b

        r = groupe("ACTIONS")
        bouton(r, "📁 Répertoire", self.choisir_repertoire, couleur=NAVY_3)
        self.btn_lancer = bouton(r, "🚀 Lancer l'extraction", self.lancer_traitement,
                                 couleur=SARCELLE, actif=SARCELLE_FONCE, gras=True)
        self.btn_stop = bouton(r, "⏹ Arrêter", self.demander_arret)
        self.btn_stop.config(state="disabled", disabledforeground=TXT_DESACT)
        self.var_ajouter_suite = tk.BooleanVar(value=False)
        tk.Checkbutton(r, text="Ajouter à la session", variable=self.var_ajouter_suite,
                       bg=NAVY, fg="white", selectcolor=NAVY_2, activebackground=NAVY,
                       activeforeground="white", font=("Segoe UI", 9)).pack(side="left", padx=(6, 0))

        r = groupe("OUTILS")
        bouton(r, "💲 Grille tarifs", self.ouvrir_grille_tarifs)
        bouton(r, "📅 Récap & paiements", self.ouvrir_suivi)
        bouton(r, "💽 Enregistrer", self.sauvegarder_session_fichier)
        bouton(r, "📂 Charger", self.charger_session_fichier)

        r = groupe("EXPORT EXCEL")
        bouton(r, "📊 Export Standard", lambda: self.exporter_excel(multi_onglets=False),
               couleur=SARCELLE, actif=SARCELLE_FONCE, gras=True)
        bouton(r, "📑 Multi-onglets", lambda: self.exporter_excel(multi_onglets=True),
               couleur=SARCELLE_CLAIR, actif=SARCELLE_CLAIR, fg=NAVY, gras=True)

        bandes = tk.Canvas(bandeau, height=9, bg=NAVY, highlightthickness=0)
        bandes.pack(side="bottom", fill="x")

        def dessiner_bandes(_e=None):
            bandes.delete("all")
            largeur = bandes.winfo_width()
            for x in range(-10, largeur + 30, 30):
                bandes.create_polygon(x, 9, x + 12, 9, x + 22, 0, x + 10, 0, fill=ROUGE, outline="")
                bandes.create_polygon(x + 15, 9, x + 19, 9, x + 29, 0, x + 25, 0, fill=BANDE2, outline="")
        bandes.bind("<Configure>", dessiner_bandes)

        # ---------- Zone principale ----------
        main = tk.Frame(self, bg=FOND)
        main.pack(side="top", fill="both", expand=True, padx=14, pady=(8, 10))
        self.frame_main = main

        entete = tk.Frame(main, bg=FOND)
        entete.pack(fill="x")
        onglet = tk.Canvas(entete, width=30, height=40, bg=FOND, highlightthickness=0)
        onglet.pack(side="left")
        onglet.create_polygon(0, 40, 14, 0, 30, 0, 16, 40, fill=ROUGE, outline="")
        self.lbl_titre_page = tk.Label(entete, text="Tableau de bord", bg=NAVY, fg="white",
                                       font=("Segoe UI", 18, "bold"), padx=16, pady=2)
        self.lbl_titre_page.pack(side="left")
        self.lbl_dossier = tk.Label(entete, text="Aucun répertoire sélectionné", bg=FOND, fg=ACCENT_TXT,
                                    font=("Segoe UI", 10, "bold"))
        self.lbl_dossier.pack(side="right")

        # Pied de page partagé : statut à gauche, signature grise en bas à droite.
        barre_bas = tk.Frame(main, bg=FOND)
        barre_bas.pack(side="bottom", fill="x", pady=(6, 0))
        self.lbl_statut = tk.Label(barre_bas, text="Prêt.", bg=FOND, fg=TXT_MUT, anchor="w", font=("Segoe UI", 9))
        self.lbl_statut.pack(side="left", fill="x", expand=True)
        self.lbl_signature = tk.Label(barre_bas, text="Diraf Architecture", bg=FOND, fg=SIGNATURE,
                                      anchor="e", font=("Segoe UI", 9))
        self.lbl_signature.pack(side="right", padx=(12, 2))

        # Cartes de statistiques
        kpis = tk.Frame(main, bg=FOND)
        self.frame_kpis = kpis
        kpis.pack(fill="x", pady=(8, 6))
        for i in range(5):
            kpis.columnconfigure(i, weight=1, uniform="kpi")
        f1, self.kpi_bons, self.kpi_bons_sub = self._kpi(kpis, "Bons lus", KPI1)
        f2, self.kpi_vol, self.kpi_vol_sub = self._kpi(kpis, "Volume livré", KPI2)
        f3, self.kpi_ttc, self.kpi_ttc_sub = self._kpi(kpis, "Total TTC session", CARTE)
        f4, self.kpi_ecarts, self.kpi_ecarts_sub = self._kpi(kpis, "Écarts Demandé / Livré", KPI4)
        for col, f in enumerate([f1, f2, f3, f4]):
            f.grid(row=0, column=col, sticky="nsew", padx=6)

        # Anneau de répartition du volume par fournisseur (style « Allocation Summary »)
        self.carte_donut = Carte(kpis)
        self.carte_donut.grid(row=0, column=4, sticky="nsew", padx=6)
        tk.Label(self.carte_donut, text="Volume par fournisseur", bg=CARTE, fg=TXT_MUT,
                 font=("Segoe UI", 9, "bold")).pack(anchor="w", padx=16, pady=(12, 4))
        corps_donut = tk.Frame(self.carte_donut, bg=CARTE)
        corps_donut.pack(anchor="w", padx=16, pady=(0, 12))
        self.canvas_donut = tk.Canvas(corps_donut, width=84, height=84, bg=CARTE, highlightthickness=0)
        self.canvas_donut.pack(side="left")
        self.frame_legende = tk.Frame(corps_donut, bg=CARTE)
        self.frame_legende.pack(side="left", padx=(12, 0), anchor="w")

        # Zone d'outils : Paramètres, clés API, grille, récap, paiements et édition
        # partagent cette place, juste au-dessus de la progression et du tableau.
        self.slot = tk.Frame(main, bg=FOND)
        self.slot.pack(fill="x", pady=(0, 6))
        carte_p = self._carte(self.slot, "Paramètres de facturation")
        self.frame_parametres = carte_p
        carte_p.pack(fill="x")
        self.vues_slot = {"param": carte_p}
        self.vue_courante = "param"
        ligne = ttk.Frame(carte_p)
        ligne.pack(fill="x", padx=12, pady=(0, 6))

        self.var_pompe_active = tk.BooleanVar(value=True)
        ttk.Checkbutton(ligne, text="Frais de pompe", variable=self.var_pompe_active).pack(side="left", padx=4)
        ttk.Label(ligne, text="Forfait min (DA) :").pack(side="left", padx=(12, 3))
        self.entry_forfait = ttk.Entry(ligne, width=10)
        self.entry_forfait.insert(0, "20000")
        self.entry_forfait.pack(side="left", padx=3)
        ttk.Label(ligne, text="Seuil inclus (m³) :").pack(side="left", padx=(12, 3))
        self.entry_seuil = ttk.Entry(ligne, width=7)
        self.entry_seuil.insert(0, "40")
        self.entry_seuil.pack(side="left", padx=3)
        ttk.Label(ligne, text="Supp. (DA/m³) :").pack(side="left", padx=(12, 3))
        self.entry_prix_sup = ttk.Entry(ligne, width=9)
        self.entry_prix_sup.insert(0, "500")
        self.entry_prix_sup.pack(side="left", padx=3)
        ttk.Label(ligne, text="TVA (%) :").pack(side="left", padx=(12, 3))
        self.entry_tva = ttk.Entry(ligne, width=6)
        self.entry_tva.insert(0, "19")
        self.entry_tva.pack(side="left", padx=3)
        ttk.Label(ligne, text="Tolérance (±%) :").pack(side="left", padx=(12, 3))
        self.entry_tolerance = ttk.Entry(ligne, width=6)
        self.entry_tolerance.insert(0, "5")
        self.entry_tolerance.pack(side="left", padx=3)

        ligne2 = ttk.Frame(carte_p)
        ligne2.pack(fill="x", padx=12, pady=(0, 6))
        ttk.Label(ligne2, text="Prix unitaires HT : définis par fournisseur et par dosage (bouton « Grille tarifs » dans le menu).",
                  style="Muet.TLabel").pack(side="left", padx=4)
        self.lbl_grille = ttk.Label(ligne2, text="", style="Muet.TLabel")
        self.lbl_grille.pack(side="right", padx=4)

        # Progression
        self.progress = ttk.Progressbar(main, mode="determinate", style="Horizontal.TProgressbar")
        self.progress.pack(fill="x", pady=(0, 8))

        # Tableau des bons (carte)
        carte_t = self._carte(main, "Bons extraits  •  double-cliquez sur une ligne pour corriger")
        self.frame_tableau = carte_t
        carte_t.pack(fill="both", expand=True)

        filtres = ttk.Frame(carte_t)
        filtres.pack(fill="x", padx=12, pady=(0, 8))
        self.combo_client = self._combo_filtre(filtres, "Client :", ["Tous les clients"], 14)
        self.combo_projet = self._combo_filtre(filtres, "Projet :", ["Tous les projets"], 14)
        self.combo_fournisseur = self._combo_filtre(filtres, "Fournisseur :", ["Tous les fournisseurs"], 15)
        self.combo_date = self._combo_filtre(filtres, "Date :", ["Toutes les dates"], 11)

        self.specs_filtres = [
            (self.combo_client, "Client", "Tous les clients"),
            (self.combo_projet, "Projet", "Tous les projets"),
            (self.combo_fournisseur, "Fournisseur", "Tous les fournisseurs"),
            (self.combo_date, "Date Livraison", "Toutes les dates"),
        ]

        ttk.Button(filtres, text="Réinitialiser", style="Ghost.TButton",
                   command=self.reinitialiser_filtres).pack(side="left", padx=10)
        self.var_only_ecarts = tk.BooleanVar(value=False)
        ttk.Checkbutton(filtres, text="Écarts seulement", variable=self.var_only_ecarts,
                        command=self.appliquer_filtres).pack(side="left", padx=8)

        self.lbl_alertes = ttk.Label(filtres, text="", style="Muet.TLabel", font=("Segoe UI", 9, "bold"))
        self.lbl_alertes.pack(side="right", padx=10)
        self.lbl_filtre_info = ttk.Label(filtres, text="0 / 0 bon(s) affiché(s)", style="Muet.TLabel")
        self.lbl_filtre_info.pack(side="right", padx=10)

        cadre_tree = ttk.Frame(carte_t)
        cadre_tree.pack(fill="both", expand=True, padx=12, pady=(0, 12))
        self.colonnes = COLONNES
        self.tree = ttk.Treeview(cadre_tree, columns=self.colonnes, show="headings", height=11)
        # Largeurs serrées : les 15 colonnes tiennent dans la fenêtre sans défilement horizontal.
        largeurs = {
            "Fichier": 88, "Date Livraison": 82, "N° Bon (Camion N°)": 92, "Chauffeur": 80,
            "Immatriculation": 84, "Heure Sortie": 66, "Qté Demandée (m³)": 86,
            "Qté Livrée Camion (m³)": 92, "Qté Livrée Cumulée (m³)": 98, "Écart (m³)": 66,
            "Statut Écart": 94, "Dosage (kg/m³)": 74, "Fournisseur": 108, "Client": 66, "Projet": 66,
        }
        for col in self.colonnes:
            self.tree.heading(col, text=col)
            # Seule la colonne Fournisseur absorbe l'espace restant.
            self.tree.column(col, width=largeurs.get(col, 90), minwidth=48, anchor="center",
                             stretch=(col == "Fournisseur"))
        self.tree.column("Fichier", anchor="w")
        self.tree.tag_configure("alerte", background=ALERTE_FOND)
        self.tree.tag_configure("erreur", background=ERR_FOND)
        self.tree.bind("<Double-1>", self.editer_ligne)

        scrollbar_y = ttk.Scrollbar(cadre_tree, orient="vertical", command=self.tree.yview)
        scrollbar_x = ttk.Scrollbar(cadre_tree, orient="horizontal", command=self.tree.xview)
        self.tree.configure(yscroll=scrollbar_y.set, xscroll=scrollbar_x.set)
        scrollbar_y.pack(side="right", fill="y")
        scrollbar_x.pack(side="bottom", fill="x")
        self.tree.pack(side="left", fill="both", expand=True)

        self.maj_info_grille()
        self.maj_kpis()
        self.creer_page_api(self.slot)

    def creer_page_api(self, parent):
        """Construit la page de gestion des clés à l'intérieur de la fenêtre principale."""
        self.frame_api = tk.Frame(parent, bg=FOND)
        self.vues_slot["api"] = self.frame_api
        card = tk.Frame(self.frame_api, bg=CARTE, highlightbackground=CARTE_BORD, highlightthickness=1)
        card.pack(fill="both", expand=True, padx=4, pady=4)
        top = tk.Frame(card, bg=CARTE)
        top.pack(fill="x", padx=22, pady=(18, 6))
        tk.Label(top, text="Accès Gemini", bg=CARTE, fg=NAVY, font=("Segoe UI", 16, "bold")).pack(side="left")
        tk.Label(top, text=f"{VERSION}", bg=CARTE_ALT, fg=NAVY, font=("Segoe UI", 9, "bold"),
                 padx=10, pady=5).pack(side="right")
        tk.Label(card, text="Ajoutez chaque clé dans son champ. Le pool utilise automatiquement les clés disponibles en parallèle.",
                 bg=CARTE, fg=TXT_MUT, font=("Segoe UI", 10), anchor="w", justify="left", wraplength=860).pack(fill="x", padx=22, pady=(0, 6))
        tk.Label(card, text="Les clés sont conservées dans config_extracteur.json en clair sur cet ordinateur.",
                 bg=CARTE, fg=AVERTISSEMENT, font=("Segoe UI", 9), anchor="w").pack(fill="x", padx=22, pady=(0, 12))

        list_outer = tk.Frame(card, bg=CARTE)
        list_outer.pack(fill="both", expand=True, padx=22, pady=(0, 10))
        self.api_canvas = tk.Canvas(list_outer, bg=CARTE, highlightthickness=0, height=150)
        api_scroll = ttk.Scrollbar(list_outer, orient="vertical", command=self.api_canvas.yview)
        self.api_rows_container = tk.Frame(self.api_canvas, bg=CARTE)
        self.api_rows_container.bind("<Configure>", lambda _e: self.api_canvas.configure(scrollregion=self.api_canvas.bbox("all")))
        self.api_canvas_window = self.api_canvas.create_window((0, 0), window=self.api_rows_container, anchor="nw")
        self.api_canvas.configure(yscrollcommand=api_scroll.set)
        self.api_canvas.bind("<Configure>", lambda e: self.api_canvas.itemconfigure(self.api_canvas_window, width=e.width))
        self.api_canvas.pack(side="left", fill="both", expand=True)
        api_scroll.pack(side="right", fill="y")

        actions = tk.Frame(card, bg=CARTE)
        actions.pack(fill="x", padx=22, pady=(0, 16))
        tk.Button(actions, text="＋ Ajouter une clé", command=self.ajouter_champ_api,
                  bg=CARTE_ALT, fg=TXT, activebackground=CARTE_BORD, relief="flat",
                  padx=14, pady=8, font=("Segoe UI", 9, "bold"), cursor="hand2").pack(side="left")
        tk.Button(actions, text="Obtenir une clé Gemini", command=lambda: webbrowser.open("https://aistudio.google.com/apikey"),
                  bg=CARTE_ALT, fg=TXT, activebackground=CARTE_BORD, relief="flat",
                  padx=14, pady=8, font=("Segoe UI", 9), cursor="hand2").pack(side="left", padx=8)
        tk.Button(actions, text="Enregistrer les clés", command=self.enregistrer_champs_api,
                  bg=SARCELLE, fg="white", activebackground=SARCELLE_FONCE, relief="flat",
                  padx=16, pady=8, font=("Segoe UI", 9, "bold"), cursor="hand2").pack(side="right", padx=(8, 0))
        tk.Button(actions, text="Retour au tableau de bord", command=self.retour_tableau_de_bord,
                  bg=NAVY_2, fg="white", activebackground=NAVY_3, relief="flat",
                  padx=14, pady=8, font=("Segoe UI", 9, "bold"), cursor="hand2").pack(side="right")

    def rafraichir_champs_api(self):
        for child in self.api_rows_container.winfo_children():
            child.destroy()
        self.api_fields = []
        values = self.api_keys[:] if self.api_keys else [""]
        for value in values:
            self.ajouter_champ_api(value)

    def ajouter_champ_api(self, value=""):
        if not hasattr(self, "api_rows_container"):
            return
        row = tk.Frame(self.api_rows_container, bg=CARTE_ALT, padx=8, pady=8)
        row.pack(fill="x", pady=4)
        entry = tk.Entry(row, show="*", bg=SAISIE, fg=TXT, relief="flat", font=("Consolas", 10),
                         insertbackground=TXT)
        entry.insert(0, value)
        entry.pack(side="left", fill="x", expand=True, ipady=7, padx=(0, 6))
        self.api_fields.append((row, entry))
        tk.Button(row, text="Coller", command=lambda r=row, e=entry: self.collers_depuis_presse_papiers(r, e),
                  bg=SARCELLE, fg="white", activebackground=SARCELLE_FONCE, relief="flat",
                  padx=12, pady=6, cursor="hand2").pack(side="left", padx=3)
        show = tk.Button(row, text="Afficher", width=8, bg=SAISIE, fg=TXT, relief="flat", cursor="hand2")
        def basculer():
            masque = entry.cget("show") == "*"
            entry.configure(show="" if masque else "*")
            show.configure(text="Masquer" if masque else "Afficher")
        show.configure(command=basculer)
        show.pack(side="left", padx=3)
        def retirer():
            self.api_fields = [(r, e) for r, e in self.api_fields if r is not row]
            row.destroy()
            if not self.api_fields:
                self.ajouter_champ_api()
        tk.Button(row, text="Retirer", command=retirer, bg=ROUGE, fg="white",
                  activebackground=ALERTE, relief="flat", padx=10, pady=6, cursor="hand2").pack(side="left", padx=(3, 0))
        return entry

    def collers_depuis_presse_papiers(self, row, entry):
        try:
            text = self.clipboard_get()
        except tk.TclError:
            messagebox.showwarning("Presse-papiers vide", "Copiez d’abord une clé API, puis cliquez sur Coller.")
            return
        keys = [line.strip() for line in text.splitlines() if line.strip()]
        if not keys:
            messagebox.showwarning("Presse-papiers vide", "Aucune clé API détectée.")
            return
        start = next((i for i, (r, _e) in enumerate(self.api_fields) if r is row), 0)
        for offset, key in enumerate(keys):
            idx = start + offset
            while idx >= len(self.api_fields):
                self.ajouter_champ_api()
            target = self.api_fields[idx][1]
            target.delete(0, "end")
            target.insert(0, key)
        self.api_fields[start][1].focus_set()

    def enregistrer_champs_api(self):
        self.api_keys = list(dict.fromkeys(e.get().strip() for _r, e in self.api_fields if e.get().strip()))
        self.maj_resume_cles()
        self.sauvegarder_silencieux()
        self.lbl_statut.config(text=f"{len(self.api_keys)} clé(s) API enregistrée(s).")


    TITRES_VUES = {
        "param": "Tableau de bord",
        "api": "Paramètres API Gemini",
        "grille": "Grille tarifs fournisseurs",
        "suivi": "Récap & paiements",
        "paiement": "Paiement fournisseur",
        "edition": "Modifier un bon",
    }

    def _montrer_slot(self, nom):
        """Affiche une seule vue dans la zone d'outils, à la place des Paramètres de facturation."""
        for cle, widget in self.vues_slot.items():
            if cle == nom:
                widget.pack(fill="x")
            else:
                widget.pack_forget()
        self.vue_courante = nom
        self.api_page_active = nom != "param"
        self.lbl_titre_page.config(text=self.TITRES_VUES.get(nom, "Tableau de bord"))

    def _preparer_vue(self, nom):
        """Renvoie la vue d'outil `nom` vidée, en la créant si nécessaire."""
        vue = self.vues_slot.get(nom)
        if vue is None:
            vue = Carte(self.slot)
            self.vues_slot[nom] = vue
        else:
            vue.vider()
        return vue

    def _entete_outil(self, parent, titre, aide=""):
        bar = tk.Frame(parent, bg=CARTE)
        bar.pack(fill="x", padx=12, pady=(8, 4))
        tk.Label(bar, text=titre, bg=CARTE, fg=NAVY, font=("Segoe UI", 12, "bold")).pack(side="left")
        tk.Button(bar, text="← Tableau de bord", command=self.retour_tableau_de_bord,
                  bg=NAVY_2, fg="white", activebackground=NAVY_3, activeforeground="white",
                  relief="flat", bd=0, padx=10, pady=3, font=("Segoe UI", 9, "bold"),
                  cursor="hand2").pack(side="right")
        if aide:
            tk.Label(bar, text=aide, bg=CARTE, fg=TXT_MUT, font=("Segoe UI", 9)).pack(side="left", padx=14)
        return bar

    def afficher_page_api(self):
        self.rafraichir_champs_api()
        self._montrer_slot("api")


    def retour_tableau_de_bord(self):
        self._montrer_slot("param")

    def _combo_filtre(self, parent, libelle, valeurs, largeur):
        ttk.Label(parent, text=libelle).pack(side="left", padx=(10, 4), pady=5)
        combo = ttk.Combobox(parent, values=valeurs, state="readonly", width=largeur)
        combo.current(0)
        combo.pack(side="left", padx=4, pady=5)
        combo.bind("<<ComboboxSelected>>", lambda e: self.appliquer_filtres())
        return combo

    # ==========================================================
    # PARAMÈTRES, CONFIGURATION & SESSIONS JSON
    # ==========================================================
    def lire_tolerance(self):
        return max(0.0, parse_nombre(self.entry_tolerance.get()))

    def lire_parametres(self):
        tva_pct = self.parse_float(self.entry_tva.get())
        if tva_pct == 0 and self.entry_tva.get().strip() != "0":
            tva_pct = 19.0
        return {
            "pompe_active": bool(self.var_pompe_active.get()),
            "forfait": self.parse_float(self.entry_forfait.get()) or 20000.0,
            "seuil": self.parse_float(self.entry_seuil.get()) or 40.0,
            "prix_sup": self.parse_float(self.entry_prix_sup.get()) or 500.0,
            "tva_pct": tva_pct,
            "tolerance": self.lire_tolerance(),
        }

    def appliquer_parametres(self, params):
        if "pompe_active" in params:
            self.var_pompe_active.set(bool(params["pompe_active"]))
        for cle, attr in CHAMPS_PARAM:
            if cle in params:
                widget = getattr(self, attr)
                widget.delete(0, "end")
                widget.insert(0, str(params[cle]))

    def lire_grille_depuis(self, data):
        if "grille_tarifs" in data:
            return normaliser_grille(data["grille_tarifs"])
        if "pu_dosages" in data:  # ancienne version (v10)
            return normaliser_grille({TARIF_DEFAUT: data["pu_dosages"]})
        return normaliser_grille({})

    def maj_info_grille(self):
        nb = len([k for k in self.grille_tarifs if k != TARIF_DEFAUT])
        self.lbl_grille.config(text=f"{nb} fournisseur(s) dans la grille")

    def maj_resume_cles(self):
        if hasattr(self, "lbl_api_resume"):
            n = len(self.api_keys)
            self.lbl_api_resume.config(text=f"{n} clé(s) prête(s) — rotation automatique" if n else "Aucune clé configurée")

    def ouvrir_gestion_cles(self):
        """Ouvre les paramètres API dans la zone centrale, sans créer de fenêtre séparée."""
        self.afficher_page_api()

    def charger_config(self):
        if not os.path.exists(CONFIG_FILE):
            return
        try:
            with open(CONFIG_FILE, "r", encoding="utf-8") as f:
                data = json.load(f)
            saved_keys = data.get("api_keys", [])
            if not isinstance(saved_keys, list):
                saved_keys = []
            if not saved_keys and data.get("api_key"):
                saved_keys = [data.get("api_key")]
            self.api_keys = [str(k).strip() for k in saved_keys if str(k).strip()]
            self.maj_resume_cles()
            self.appliquer_parametres(data)
            self.grille_tarifs = self.lire_grille_depuis(data)
            self.maj_info_grille()
            dernier_dossier = data.get("dernier_dossier", "")
            if dernier_dossier and os.path.isdir(dernier_dossier):
                self.charger_images_du_dossier(dernier_dossier)
        except Exception:
            pass

    def sauvegarder_config(self):
        self.sauvegarder_silencieux()
        messagebox.showinfo("Sauvegardé", "Paramètres et grille tarifaire enregistrés.")

    def sauvegarder_silencieux(self):
        try:
            with open(CONFIG_FILE, "w", encoding="utf-8") as f:
                json.dump({
                    "api_keys": self.api_keys,
                    "api_key": self.api_keys[0] if self.api_keys else "",  # compatibilité avec la v11
                    "dernier_dossier": self.dossier_selectionne,
                    "forfait_pompe": self.entry_forfait.get().strip(),
                    "seuil_pompe": self.entry_seuil.get().strip(),
                    "prix_sup_pompe": self.entry_prix_sup.get().strip(),
                    "tva_pct": self.entry_tva.get().strip(),
                    "tolerance_ecart_pct": self.entry_tolerance.get().strip(),
                    "grille_tarifs": self.grille_tarifs,
                    "mode": getattr(self, "mode", "sombre"),
                }, f, ensure_ascii=False, indent=2)
        except Exception:
            pass

    def construire_payload_session(self):
        return {
            "version": VERSION,
            "dossier_source": self.dossier_selectionne,
            "parametres": {
                "pompe_active": self.var_pompe_active.get(),
                "forfait_pompe": self.entry_forfait.get().strip(),
                "seuil_pompe": self.entry_seuil.get().strip(),
                "prix_sup_pompe": self.entry_prix_sup.get().strip(),
                "tva_pct": self.entry_tva.get().strip(),
                "tolerance_ecart_pct": self.entry_tolerance.get().strip(),
            },
            "grille_tarifs": self.grille_tarifs,
            "paiements": self.paiements,
            "resultats": self.resultats,
        }

    def sauvegarder_session_auto(self):
        try:
            with open(SESSION_AUTO_FILE, "w", encoding="utf-8") as f:
                json.dump(self.construire_payload_session(), f, ensure_ascii=False, indent=2)
        except Exception:
            pass

    def charger_session_auto(self):
        if os.path.exists(SESSION_AUTO_FILE):
            try:
                with open(SESSION_AUTO_FILE, "r", encoding="utf-8") as f:
                    payload = json.load(f)
                self.appliquer_payload_session(payload)
                if self.resultats:
                    self.lbl_statut.config(
                        text=f"Session précédente restaurée automatiquement ({len(self.resultats)} bon(s))."
                    )
            except Exception:
                pass

    def sauvegarder_session_fichier(self):
        if not self.resultats:
            messagebox.showwarning("Session vide", "Aucune donnée extraite à sauvegarder.")
            return

        nom_defaut = "Session_Bons_Beton.json"
        if self.dossier_selectionne:
            nom_dossier = os.path.basename(self.dossier_selectionne)
            if nom_dossier:
                nom_defaut = f"Session_{self.nettoyer_nom_fichier(nom_dossier)}.json"

        chemin = filedialog.asksaveasfilename(
            title="Enregistrer la session extraite",
            defaultextension=".json",
            filetypes=[("Fichier Session JSON", "*.json")],
            initialdir=self.dossier_selectionne or os.getcwd(),
            initialfile=nom_defaut
        )
        if not chemin:
            return

        with open(chemin, "w", encoding="utf-8") as f:
            json.dump(self.construire_payload_session(), f, ensure_ascii=False, indent=2)
        messagebox.showinfo("Session enregistrée", f"Session sauvegardée :\n{chemin}")

    def charger_session_fichier(self):
        chemin = filedialog.askopenfilename(
            title="Charger une session sauvegardée (.json)",
            filetypes=[("Fichier Session JSON", "*.json")],
            initialdir=self.dossier_selectionne or os.getcwd()
        )
        if not chemin:
            return

        try:
            with open(chemin, "r", encoding="utf-8") as f:
                payload = json.load(f)
            self.appliquer_payload_session(payload)
            self.sauvegarder_session_auto()
            self.lbl_statut.config(text=f"Session chargée : {os.path.basename(chemin)} ({len(self.resultats)} bon(s)).")
            messagebox.showinfo("Session chargée", f"{len(self.resultats)} bon(s) chargé(s) sans relancer l'extraction.")
        except Exception as e:
            messagebox.showerror("Erreur de lecture", f"Impossible de charger ce fichier session :\n{e}")

    def appliquer_payload_session(self, payload):
        if isinstance(payload, list):
            self.resultats = payload
        elif isinstance(payload, dict):
            self.resultats = payload.get("resultats", [])
            dossier_src = payload.get("dossier_source", "")
            if dossier_src and os.path.isdir(dossier_src):
                self.charger_images_du_dossier(dossier_src)
            params = payload.get("parametres", {})
            self.appliquer_parametres(params)
            if "grille_tarifs" in payload or "pu_dosages" in params:
                self.grille_tarifs = self.lire_grille_depuis(
                    payload if "grille_tarifs" in payload else {"pu_dosages": params["pu_dosages"]}
                )
            paiements = payload.get("paiements", [])
            self.paiements = paiements if isinstance(paiements, list) else []

        self.resultats = [normaliser_ligne(r) for r in self.resultats if isinstance(r, dict)]
        self.maj_info_grille()
        self.rafraichir_vue_complete()

    # ==========================================================
    # SELECTION REPERTOIRE & EXTRACTION IA
    # ==========================================================
    def choisir_repertoire(self):
        dossier = filedialog.askdirectory(title="Sélectionner le répertoire contenant les images de bons")
        if dossier:
            self.charger_images_du_dossier(dossier)
            self.sauvegarder_silencieux()

    def charger_images_du_dossier(self, dossier):
        self.dossier_selectionne = dossier
        exts = (".jpg", ".jpeg", ".png", ".bmp", ".webp", ".tif", ".tiff")
        fichiers = sorted([
            os.path.join(dossier, f) for f in os.listdir(dossier)
            if os.path.isfile(os.path.join(dossier, f)) and f.lower().endswith(exts)
        ])
        self.fichiers_images = fichiers
        nom_dossier = os.path.basename(dossier) or dossier
        self.lbl_dossier.config(text=f"📂 {nom_dossier}  —  {len(fichiers)} image(s) prête(s)")

    def demander_arret(self):
        self.arret_demande = True
        self.lbl_statut.config(text="Arrêt demandé après l'image en cours...")

    def preparer_image_optimisee(self, chemin):
        with Image.open(chemin) as img:
            img = ImageOps.exif_transpose(img).convert("RGB")
            img = ImageOps.autocontrast(img, cutoff=1)
            img = ImageEnhance.Contrast(img).enhance(1.35)
            img = ImageEnhance.Sharpness(img).enhance(1.5)
            return img

    def lancer_traitement(self):
        api_keys = list(dict.fromkeys(k.strip() for k in self.api_keys if k.strip()))
        if not api_keys:
            self.ouvrir_gestion_cles()
            self.lbl_statut.config(text="Ajoutez une clé API sur cette page, puis enregistrez-la avant l'extraction.")
            return
        if not self.dossier_selectionne or not os.path.isdir(self.dossier_selectionne):
            messagebox.showwarning("Répertoire manquant", "Veuillez sélectionner votre répertoire d'images.")
            return
        if self.api_page_active:
            self.retour_tableau_de_bord()

        self.sauvegarder_silencieux()
        self.charger_images_du_dossier(self.dossier_selectionne)
        if not self.fichiers_images:
            messagebox.showwarning("Dossier vide", "Aucune image trouvée dans ce répertoire.")
            return

        if self.var_ajouter_suite.get() and self.resultats:
            deja_lus = {r.get("Fichier") for r in self.resultats if r.get("N° Bon (Camion N°)") != "ERREUR"}
            a_traiter = [f for f in self.fichiers_images if os.path.basename(f) not in deja_lus]
            if not a_traiter:
                messagebox.showinfo("Déjà à jour", "Toutes les images de ce répertoire sont déjà présentes dans la session.")
                return
            self.resultats = [r for r in self.resultats if r.get("N° Bon (Camion N°)") != "ERREUR"]
        else:
            a_traiter = list(self.fichiers_images)
            self.resultats.clear()
            self.resultats_affiches.clear()
            self.reinitialiser_filtres()

        self.arret_demande = False
        self.btn_lancer.config(state="disabled")
        self.btn_stop.config(state="normal")
        threading.Thread(target=self.traiter_dossier, args=(api_keys, a_traiter), daemon=True).start()

    def trouver_modele_disponible(self, client):
        try:
            disponibles = []
            for m in client.models.list():
                nom = getattr(m, "name", "")
                if nom.startswith("models/"):
                    nom = nom.replace("models/", "", 1)
                if "flash" in nom.lower() or "hydrogen" in nom.lower():
                    disponibles.append(nom)
            for pref in MODELES_GRATUITS:
                if pref in disponibles:
                    return pref
            if disponibles:
                return disponibles[0]
        except Exception:
            pass
        return MODELES_GRATUITS[0]

    def analyser_avec_gemini(self, client, chemin):
        img = self.preparer_image_optimisee(chemin)
        modeles_a_tester = [self.modele_actif] + [m for m in MODELES_GRATUITS if m != self.modele_actif]

        dernier_err = None
        for modele in modeles_a_tester:
            for tentative in range(2):
                try:
                    response = client.models.generate_content(
                        model=modele,
                        contents=[img, PROMPT_EXTRACTION],
                        config=types.GenerateContentConfig(
                            response_mime_type="application/json",
                            temperature=0.0
                        )
                    )
                    self.modele_actif = modele
                    texte = response.text.strip()
                    texte = re.sub(r"^```json\s*|\s*```$", "", texte)
                    data = json.loads(texte)
                    if isinstance(data, list) and len(data) > 0:
                        return data[0]
                    return data
                except Exception as e:
                    dernier_err = e
                    err = str(e)
                    if "404" in err or "NOT_FOUND" in err:
                        break
                    if "429" in err or "RESOURCE_EXHAUSTED" in err:
                        # La pause de 35 s et la rotation vers une autre clé sont gérées par le pool.
                        raise
                    raise
        raise dernier_err

    def extraire_num_camion(self, data):
        val_directe = data.get("num_rotation_camion")
        if val_directe is not None:
            try:
                return int(float(str(val_directe).strip()))
            except ValueError:
                pass
        bon_complet = str(data.get("numero_bon_complet") or "")
        nombres = re.findall(r"\d+", bon_complet)
        if nombres:
            return int(nombres[-1])
        return ""

    def parse_float(self, val):
        return parse_nombre(val)

    # ==========================================================
    # CALCULS : QUANTITÉS, ÉCARTS, FILTRES & TABLEAU
    # ==========================================================
    def recalculer_quantites_individuelles(self):
        def cle_tri(item):
            num = item.get("N° Bon (Camion N°)")
            num_int = int(num) if isinstance(num, int) or (isinstance(num, str) and num.isdigit()) else 9999
            return (
                date_iso(item.get("Date Livraison")) or str(item.get("Date Livraison") or ""),
                str(item.get("Fournisseur") or ""),
                str(item.get("Client") or ""),
                str(item.get("Projet") or ""),
                num_int,
                str(item.get("Heure Sortie") or ""),
            )

        self.resultats.sort(key=cle_tri)

        cumul_precedent_par_cle = {}
        for ligne in self.resultats:
            cle = (
                str(ligne.get("Date Livraison") or "").strip(),
                str(ligne.get("Fournisseur") or "").strip().upper(),
                str(ligne.get("Client") or "").strip().upper(),
                str(ligne.get("Projet") or "").strip().upper(),
            )
            cumul_actuel = parse_nombre(ligne.get("Qté Livrée Cumulée (m³)"))
            num_camion = ligne.get("N° Bon (Camion N°)")

            if cumul_actuel <= 0:
                ligne["Qté Livrée Camion (m³)"] = 0.0
                continue

            if cle not in cumul_precedent_par_cle or num_camion == 1:
                qte_indiv = cumul_actuel
            else:
                diff = round(cumul_actuel - cumul_precedent_par_cle[cle], 3)
                qte_indiv = diff if diff > 0 else cumul_actuel

            ligne["Qté Livrée Camion (m³)"] = qte_indiv
            cumul_precedent_par_cle[cle] = cumul_actuel

        self.calculer_ecarts()

    def calculer_ecarts(self):
        tol = self.lire_tolerance()
        for r in self.resultats:
            if r.get("N° Bon (Camion N°)") == "ERREUR":
                r["Écart (m³)"] = None
                r["Statut Écart"] = "—"
                continue
            ecart, statut = calculer_ecart(
                parse_nombre(r.get("Qté Demandée (m³)")),
                parse_nombre(r.get("Qté Livrée Camion (m³)")),
                tol,
            )
            r["Écart (m³)"] = ecart
            r["Statut Écart"] = statut

    def mettre_a_jour_listes_filtres(self):
        for combo, cle, tous in self.specs_filtres:
            sel = combo.get()
            valeurs = {str(r.get(cle) or "").strip() for r in self.resultats} - {""}
            if cle == "Date Livraison":
                vals = sorted(valeurs, key=lambda d: date_iso(d) or d)
            else:
                vals = sorted(valeurs)
            tout = [tous] + vals
            combo["values"] = tout
            combo.set(sel if sel in tout else tous)

    def reinitialiser_filtres(self):
        for combo, _cle, tous in self.specs_filtres:
            combo["values"] = [tous]
            combo.current(0)
        if self.resultats:
            self.mettre_a_jour_listes_filtres()
        self.var_only_ecarts.set(False)
        self.appliquer_filtres()

    def appliquer_filtres(self):
        filtres = [(combo.get(), cle, tous) for combo, cle, tous in self.specs_filtres]
        self.resultats_affiches = []
        for r in self.resultats:
            ok = True
            for sel, cle, tous in filtres:
                if sel != tous and str(r.get(cle) or "").strip() != sel:
                    ok = False
                    break
            if ok and self.var_only_ecarts.get() and not est_en_alerte(r):
                ok = False
            if ok:
                self.resultats_affiches.append(r)

        for item in self.tree.get_children():
            self.tree.delete(item)
        for ligne in self.resultats_affiches:
            if ligne.get("N° Bon (Camion N°)") == "ERREUR":
                tag = ("erreur",)
            elif est_en_alerte(ligne):
                tag = ("alerte",)
            else:
                tag = ()
            valeurs = []
            for c in self.colonnes:
                v = ligne.get(c)
                if v is None:
                    v = ""
                elif c == "Écart (m³)" and isinstance(v, (int, float)):
                    v = f"{v:+.2f}"
                valeurs.append(v)
            self.tree.insert("", "end", values=tuple(valeurs), tags=tag)

        self.lbl_filtre_info.config(text=f"{len(self.resultats_affiches)} / {len(self.resultats)} bon(s) affiché(s)")
        self.maj_kpis()
        nb_alertes = sum(1 for r in self.resultats if est_en_alerte(r))
        if nb_alertes:
            self.lbl_alertes.config(text=f"⚠ {nb_alertes} bon(s) en écart Demandé/Livré", foreground=ALERTE)
        else:
            self.lbl_alertes.config(text="✔ Aucun écart Demandé/Livré" if self.resultats else "", foreground=OK_TXT)

    def rafraichir_vue_complete(self):
        self.recalculer_quantites_individuelles()
        self.mettre_a_jour_listes_filtres()
        self.appliquer_filtres()
        self.rafraichir_suivi()

    def _ligne_depuis_extraction(self, chemin, data):
        nom_fichier = os.path.basename(chemin)
        num_camion = self.extraire_num_camion(data)
        return normaliser_ligne({
            "Fichier": nom_fichier,
            "Date Livraison": str(data.get("date_livraison") or "").strip(),
            "N° Bon (Camion N°)": num_camion,
            "Chauffeur": str(data.get("chauffeur") or "").strip(),
            "Immatriculation": str(data.get("immatriculation") or "").strip(),
            "Heure Sortie": str(data.get("heure_sortie") or "").strip(),
            "Qté Demandée (m³)": self.parse_float(data.get("quantite_demandee")),
            "Qté Livrée Camion (m³)": 0.0,
            "Qté Livrée Cumulée (m³)": self.parse_float(data.get("quantite_livree_cumul")),
            "Dosage (kg/m³)": data.get("dosage") or "",
            "Client": str(data.get("client") or "").strip(),
            "Projet": str(data.get("projet") or "").strip(),
            "Fournisseur": str(data.get("fournisseur") or "").strip() or FOURNISSEUR_DEFAUT,
        })

    def _ligne_erreur_extraction(self, chemin, erreur):
        return normaliser_ligne({
            "Fichier": os.path.basename(chemin),
            "Date Livraison": str(erreur)[:45],
            "N° Bon (Camion N°)": "ERREUR",
            "Chauffeur": "", "Immatriculation": "", "Heure Sortie": "",
            "Qté Demandée (m³)": 0.0, "Qté Livrée Camion (m³)": 0.0,
            "Qté Livrée Cumulée (m³)": 0.0, "Dosage (kg/m³)": "",
            "Client": "", "Projet": "", "Fournisseur": FOURNISSEUR_DEFAUT,
        })

    def integrer_resultat_traitement(self, ligne, termines, total):
        self.resultats.append(normaliser_ligne(ligne))
        self.sauvegarder_session_auto()
        self.rafraichir_vue_complete()
        self.progress.configure(value=termines)
        self.lbl_statut.config(text=f"Image {termines}/{total} traitée; session sauvegardée automatiquement.")

    def traiter_dossier(self, api_keys, fichiers_a_traiter):
        api_keys = list(dict.fromkeys(k.strip() for k in api_keys if k.strip()))
        total = len(fichiers_a_traiter)
        if not api_keys or not total:
            self.after(0, self.fin_traitement)
            return

        # Une clé ne peut servir qu'à une requête à la fois. Le pool la rend disponible
        # après chaque image; en cas de 429, elle reste en pause 35 s puis la tâche
        # reprend avec une clé libre du pool.
        pool_cles = queue.Queue()
        clients = {}
        for cle in api_keys:
            pool_cles.put(cle)
            clients[cle] = genai.Client(api_key=cle)

        try:
            self.modele_actif = self.trouver_modele_disponible(clients[api_keys[0]])
        except Exception:
            self.modele_actif = MODELES_GRATUITS[0]

        self.after(0, lambda: self.progress.configure(maximum=total, value=0))
        self.after(0, lambda: self.lbl_statut.config(
            text=f"Extraction parallèle démarrée : {total} image(s), {len(api_keys)} clé(s) API."
        ))

        def traiter_une_image(chemin):
            dernier_err = "Erreur inconnue"
            # Les reprises font tourner la tâche vers les clés disponibles du pool.
            max_essais = max(2, len(api_keys) * 2)
            for tentative in range(max_essais):
                if self.arret_demande:
                    return None
                cle = pool_cles.get()
                quota = False
                succes = False
                try:
                    client = clients[cle]
                    data = self.analyser_avec_gemini(client, chemin)
                    succes = True
                    ligne = self._ligne_depuis_extraction(chemin, data)
                    # Limitation historique par clé pour respecter le quota gratuit.
                    time.sleep(PAUSE_GRATUITE_SEC)
                    return ligne
                except Exception as e:
                    dernier_err = str(e)
                    quota = "429" in dernier_err or "RESOURCE_EXHAUSTED" in dernier_err
                    if quota:
                        self.after(0, lambda n=os.path.basename(chemin): self.lbl_statut.config(
                            text=f"Quota atteint pour une clé; pause 35 s puis rotation automatique : {n}"
                        ))
                        time.sleep(35)
                    else:
                        # Une autre clé peut avoir une configuration ou un quota distinct.
                        time.sleep(1)
                finally:
                    pool_cles.put(cle)
                if self.arret_demande:
                    return None
            return self._ligne_erreur_extraction(chemin, dernier_err)

        nb_workers = min(len(api_keys), total)
        termines = 0
        with ThreadPoolExecutor(max_workers=nb_workers) as executor:
            futurs = {executor.submit(traiter_une_image, chemin): chemin for chemin in fichiers_a_traiter}
            for futur in as_completed(futurs):
                try:
                    ligne = futur.result()
                except Exception as e:
                    ligne = self._ligne_erreur_extraction(futurs[futur], e)
                if ligne is not None:
                    termines += 1
                    self.after(0, self.integrer_resultat_traitement, ligne, termines, total)
        self.after(0, self.fin_traitement)


    def editer_ligne(self, event):
        sel = self.tree.selection()
        if not sel:
            return
        idx_affiche = self.tree.index(sel[0])
        ligne = self.resultats_affiches[idx_affiche]

        vue = self._preparer_vue("edition")
        self._entete_outil(vue, f"✏ Modifier : {ligne['Fichier']}",
                           "Corrigez les valeurs lues, puis enregistrez pour recalculer.")

        champs = [
            "Date Livraison",
            "N° Bon (Camion N°)",
            "Chauffeur",
            "Immatriculation",
            "Heure Sortie",
            "Qté Demandée (m³)",
            "Qté Livrée Cumulée (m³)",
            "Dosage (kg/m³)",
            "Fournisseur",
            "Client",
            "Projet",
        ]
        grille = ttk.Frame(vue, padding=(12, 4, 12, 4))
        grille.pack(fill="x")
        entries = {}
        for i, ch in enumerate(champs):
            row, col = i // 2, (i % 2) * 2
            ttk.Label(grille, text=f"{ch} :").grid(row=row, column=col, sticky="w", pady=2, padx=(0, 8))
            ent = ttk.Entry(grille, width=30)
            ent.insert(0, str(ligne.get(ch, "")))
            ent.grid(row=row, column=col + 1, sticky="w", pady=2, padx=(0, 30))
            entries[ch] = ent

        def valider():
            ligne["Date Livraison"] = entries["Date Livraison"].get().strip()
            num_str = entries["N° Bon (Camion N°)"].get().strip()
            ligne["N° Bon (Camion N°)"] = int(num_str) if num_str.isdigit() else num_str
            ligne["Chauffeur"] = entries["Chauffeur"].get().strip()
            ligne["Immatriculation"] = entries["Immatriculation"].get().strip()
            ligne["Heure Sortie"] = entries["Heure Sortie"].get().strip()
            ligne["Qté Demandée (m³)"] = self.parse_float(entries["Qté Demandée (m³)"].get())
            ligne["Qté Livrée Cumulée (m³)"] = self.parse_float(entries["Qté Livrée Cumulée (m³)"].get())
            dos_str = entries["Dosage (kg/m³)"].get().strip()
            ligne["Dosage (kg/m³)"] = int(dos_str) if dos_str.isdigit() else dos_str
            ligne["Fournisseur"] = entries["Fournisseur"].get().strip() or FOURNISSEUR_DEFAUT
            ligne["Client"] = entries["Client"].get().strip()
            ligne["Projet"] = entries["Projet"].get().strip()

            self.rafraichir_vue_complete()
            self.sauvegarder_session_auto()
            self.retour_tableau_de_bord()

        barre = ttk.Frame(vue)
        barre.pack(fill="x", padx=12, pady=(6, 10))
        ttk.Button(barre, text="💾 Enregistrer et recalculer", command=valider).pack(side="right", padx=4)
        ttk.Button(barre, text="Annuler", command=self.retour_tableau_de_bord).pack(side="right", padx=4)
        self._montrer_slot("edition")

    def fin_traitement(self):
        self.btn_lancer.config(state="normal")
        self.btn_stop.config(state="disabled")
        self.lbl_statut.config(text=f"Terminé ! {len(self.resultats)} bon(s) en session (sauvegardés automatiquement).")
        if not self.resultats:
            return
        nb_alertes = sum(1 for r in self.resultats if est_en_alerte(r))
        msg = f"{len(self.resultats)} bon(s) disponibles dans la session."
        if nb_alertes:
            msg += (f"\n\n⚠ {nb_alertes} bon(s) présentent un écart Demandé/Livré "
                    f"(tolérance ±{self.lire_tolerance():g} %). Lignes en rouge dans le tableau.")
            messagebox.showwarning("Extraction terminée — écarts détectés", msg)
        else:
            messagebox.showinfo("Extraction terminée", msg)

    # ==========================================================
    # GRILLE TARIFAIRE PAR FOURNISSEUR
    # ==========================================================

    def ouvrir_grille_tarifs(self):
        vue = self._preparer_vue("grille")
        self._entete_outil(vue, "💲 Grille tarifs fournisseurs")
        tk.Label(vue, text="Double-cliquez sur une cellule (Entrée = valider, Échap = annuler). "
                           "La ligne « Défaut » s'applique aux fournisseurs non listés.",
                 bg=CARTE, fg=TXT_MUT, font=("Segoe UI", 9), anchor="w").pack(fill="x", padx=12, pady=(0, 4))

        local = copy.deepcopy(self.grille_tarifs)

        cols = ["Fournisseur"] + DOSAGES
        frame = ttk.Frame(vue)
        frame.pack(fill="x", padx=12)
        tree = ttk.Treeview(frame, columns=cols, show="headings", height=7)
        for c in cols:
            if c == "Fournisseur":
                titre = "Fournisseur"
            elif c == "Autre":
                titre = "Autre dosage"
            else:
                titre = f"Dosage {c}"
            tree.heading(c, text=titre)
            tree.column(c, width=220 if c == "Fournisseur" else 110, anchor="w" if c == "Fournisseur" else "center")
        tree.tag_configure("defaut", background=LIGNE_DEFAUT)
        tree.pack(side="left", fill="x", expand=True)
        sb = ttk.Scrollbar(frame, orient="vertical", command=tree.yview)
        tree.configure(yscroll=sb.set)
        sb.pack(side="right", fill="y")

        def rafraichir():
            tree.delete(*tree.get_children())
            ordre = [TARIF_DEFAUT] + sorted(k for k in local if k != TARIF_DEFAUT)
            for nom in ordre:
                vals = [nom] + [fmt_da(local[nom].get(d, 0.0)) for d in DOSAGES]
                tree.insert("", "end", iid=nom, values=vals, tags=("defaut",) if nom == TARIF_DEFAUT else ())

        edition = {"ent": None}

        def fermer_edition():
            if edition["ent"] is not None:
                try:
                    edition["ent"].destroy()
                except tk.TclError:
                    pass
                edition["ent"] = None

        def commencer_edition(event):
            fermer_edition()
            row = tree.identify_row(event.y)
            col = tree.identify_column(event.x)
            if not row or not col or col == "#0":
                return
            idx = int(col.replace("#", "")) - 1
            cle_col = cols[idx]
            if idx == 0 and row == TARIF_DEFAUT:
                return
            bbox = tree.bbox(row, col)
            if not bbox:
                return
            x, y, w, h = bbox
            init = row if idx == 0 else f"{local[row].get(cle_col, 0.0):.2f}"
            ent = ttk.Entry(tree)
            ent.place(x=x, y=y, width=w, height=h)
            ent.insert(0, init)
            ent.focus_set()
            ent.select_range(0, "end")
            edition["ent"] = ent
            termine = {"v": False}

            def valider(_=None):
                if termine["v"]:
                    return
                termine["v"] = True
                val = ent.get().strip()
                if idx == 0:
                    if val and val != row and val != TARIF_DEFAUT:
                        if val in local:
                            messagebox.showwarning("Doublon", f"Le fournisseur « {val} » existe déjà.", parent=self)
                        else:
                            local[val] = local.pop(row)
                else:
                    local[row][cle_col] = parse_nombre(val)
                fermer_edition()
                rafraichir()

            def annuler(_=None):
                if termine["v"]:
                    return
                termine["v"] = True
                fermer_edition()

            ent.bind("<Return>", valider)
            ent.bind("<Escape>", annuler)
            ent.bind("<FocusOut>", valider)

        tree.bind("<Double-1>", commencer_edition)

        def ajouter():
            nom = simpledialog.askstring("Nouveau fournisseur", "Nom du fournisseur :", parent=self)
            if not nom or not nom.strip():
                return
            nom = nom.strip()
            if nom in local or nom == TARIF_DEFAUT:
                messagebox.showwarning("Doublon", f"Le fournisseur « {nom} » existe déjà.", parent=self)
                return
            # Point de départ : les prix « Défaut », à ajuster ensuite
            local[nom] = {d: local[TARIF_DEFAUT].get(d, 0.0) for d in DOSAGES}
            rafraichir()
            tree.selection_set(nom)

        def supprimer():
            sel = tree.selection()
            if not sel or sel[0] == TARIF_DEFAUT:
                messagebox.showinfo("Suppression", "Sélectionnez un fournisseur (la ligne « Défaut » ne se supprime pas).", parent=self)
                return
            if messagebox.askyesno("Supprimer", f"Supprimer le fournisseur « {sel[0]} » de la grille ?", parent=self):
                local.pop(sel[0], None)
                rafraichir()

        def enregistrer():
            fermer_edition()
            self.grille_tarifs = normaliser_grille(local)
            self.sauvegarder_silencieux()
            self.sauvegarder_session_auto()
            self.maj_info_grille()
            self.rafraichir_vue_complete()
            self.retour_tableau_de_bord()

        barre = ttk.Frame(vue)
        barre.pack(fill="x", padx=12, pady=(6, 10))
        ttk.Button(barre, text="➕ Ajouter un fournisseur", command=ajouter).pack(side="left", padx=4)
        ttk.Button(barre, text="🗑 Supprimer le fournisseur", command=supprimer).pack(side="left", padx=4)
        ttk.Button(barre, text="Annuler", command=self.retour_tableau_de_bord).pack(side="right", padx=4)
        ttk.Button(barre, text="💾 Enregistrer la grille", command=enregistrer).pack(side="right", padx=4)

        self._montrer_slot("grille")
        rafraichir()

    # ==========================================================
    # RÉCAP MENSUEL & SUIVI DES PAIEMENTS
    # ==========================================================
    def total_paye(self, mois=None, fournisseur=None):
        total = 0.0
        f_cible = str(fournisseur or "").strip().upper() if fournisseur is not None else None
        for pa in self.paiements:
            if mois is not None and str(pa.get("mois") or "").strip() != mois:
                continue
            if f_cible is not None and str(pa.get("fournisseur") or "").strip().upper() != f_cible:
                continue
            total += parse_nombre(pa.get("montant"))
        return round(total, 2)

    def calculer_recap_mensuel(self, p):
        """Totaux par mois et fournisseur, calculés sur toute la session (sans filtre)."""
        valides = [r for r in self.resultats if r.get("N° Bon (Camion N°)") != "ERREUR"]
        _df_detail, df_recap = self.construire_dataframes_lot(valides, p)
        if df_recap.empty:
            return []
        df = df_recap.copy()
        df["Mois"] = df["Date de Coulage"].map(mois_de_date)
        df = df[df["Mois"] != ""]
        if df.empty:
            return []
        g = df.groupby(["Mois", "Fournisseur"], as_index=False).agg({
            "Nb Bons": "sum",
            "Livré Somme Camions (m³)": "sum",
            "Total HT (DA)": "sum",
            "Total TTC (DA)": "sum",
            "Bons en écart": "sum",
        })
        lignes = []
        for _, r in g.sort_values(["Mois", "Fournisseur"]).iterrows():
            ht = round(float(r["Total HT (DA)"]), 2)
            ttc = round(float(r["Total TTC (DA)"]), 2)
            lignes.append({
                "Mois": r["Mois"],
                "Fournisseur": r["Fournisseur"],
                "Nb Bons": int(r["Nb Bons"]),
                "m³ livrés": round(float(r["Livré Somme Camions (m³)"]), 3),
                "Total HT (DA)": ht,
                "TVA (DA)": round(ttc - ht, 2),
                "Total TTC (DA)": ttc,
                "Bons en écart": int(r["Bons en écart"]),
            })
        return lignes


    def _creer_tree(self, parent, colonnes, largeurs=None, hauteur=8):
        frame = ttk.Frame(parent)
        frame.pack(fill="both", expand=True, padx=8, pady=6)
        tree = ttk.Treeview(frame, columns=colonnes, show="headings", height=hauteur)
        for c in colonnes:
            tree.heading(c, text=c)
            tree.column(c, width=(largeurs or {}).get(c, 110), anchor="center")
        sb = ttk.Scrollbar(frame, orient="vertical", command=tree.yview)
        tree.configure(yscroll=sb.set)
        sb.pack(side="right", fill="y")
        tree.pack(side="left", fill="both", expand=True)
        tree.tag_configure("du", background=ALERTE_FOND)
        tree.tag_configure("ok", background=OK_FOND)
        return tree


    def ouvrir_suivi(self):
        """Récap mensuel et paiements, affichés dans la zone d'outils du tableau de bord."""
        vue = self._preparer_vue("suivi")
        self._entete_outil(vue, "📅 Récap & paiements", "Totaux par mois et fournisseur, paiements et soldes.")

        nb = ttk.Notebook(vue)
        nb.pack(fill="x", padx=10, pady=(0, 10))

        # Onglet 1 : récap mensuel
        t1 = ttk.Frame(nb)
        nb.add(t1, text="📅 Récap mensuel")
        self.tree_mois = self._creer_tree(
            t1,
            ("Mois", "Fournisseur", "Nb bons", "m³ livrés", "Total HT (DA)", "TVA (DA)",
             "Total TTC (DA)", "Bons en écart", "Payé (DA)", "Solde (DA)"),
            {"Fournisseur": 170, "Total HT (DA)": 130, "Total TTC (DA)": 130, "Payé (DA)": 120, "Solde (DA)": 120},
        )
        self.lbl_solde_global = ttk.Label(t1, text="", font=("Segoe UI", 9, "bold"), foreground=ACCENT_TXT, wraplength=1100)
        self.lbl_solde_global.pack(fill="x", padx=10, pady=(0, 6))

        # Onglet 2 : paiements
        t2 = ttk.Frame(nb)
        nb.add(t2, text="💳 Paiements")
        barre = ttk.Frame(t2)
        barre.pack(fill="x", padx=8, pady=(6, 0))
        ttk.Button(barre, text="➕ Ajouter un paiement", command=lambda: self.ouvrir_formulaire_paiement()).pack(side="left", padx=4)
        ttk.Button(barre, text="✏ Modifier", command=self.modifier_paiement).pack(side="left", padx=4)
        ttk.Button(barre, text="🗑 Supprimer", command=self.supprimer_paiement).pack(side="left", padx=4)
        self.lbl_totaux_paie = ttk.Label(barre, text="", font=("Segoe UI", 9, "bold"), foreground=ACCENT_TXT)
        self.lbl_totaux_paie.pack(side="right", padx=8)
        self.tree_paie = self._creer_tree(
            t2,
            tuple(COLONNES_PAIEMENT),
            {"Date paiement": 100, "Fournisseur": 170, "Mois concerné": 110, "Montant (DA)": 130, "Référence": 150, "Note": 250},
        )
        self.tree_paie.bind("<Double-1>", lambda e: self.modifier_paiement())

        self._montrer_slot("suivi")
        self.rafraichir_suivi()

    def rafraichir_suivi(self):
        self.maj_kpis()
        if self.vue_courante != "suivi":
            return
        p = self.lire_parametres()
        lignes = self.calculer_recap_mensuel(p)

        self.tree_mois.delete(*self.tree_mois.get_children())
        for l in lignes:
            paye = self.total_paye(l["Mois"], l["Fournisseur"])
            solde = round(l["Total TTC (DA)"] - paye, 2)
            self.tree_mois.insert("", "end", values=(
                l["Mois"], l["Fournisseur"], l["Nb Bons"], f"{l['m³ livrés']:.2f}",
                fmt_da(l["Total HT (DA)"]), fmt_da(l["TVA (DA)"]), fmt_da(l["Total TTC (DA)"]),
                l["Bons en écart"], fmt_da(paye), fmt_da(solde),
            ), tags=("du" if solde > 0.005 else "ok",))

        fournisseurs = sorted({l["Fournisseur"] for l in lignes} | {
            str(pa.get("fournisseur") or "").strip() or FOURNISSEUR_DEFAUT for pa in self.paiements
        })
        morceaux = []
        for f in fournisseurs:
            ttc = round(sum(l["Total TTC (DA)"] for l in lignes if l["Fournisseur"] == f), 2)
            solde = round(ttc - self.total_paye(None, f), 2)
            morceaux.append(f"{f} : solde global {fmt_da(solde)} DA")
        texte = " | ".join(morceaux) if morceaux else "Aucune donnée."
        self.lbl_solde_global.config(text="Solde global (toutes périodes, paiements non affectés inclus) — " + texte)

        self.tree_paie.delete(*self.tree_paie.get_children())
        for idx, pa in enumerate(self.paiements):
            self.tree_paie.insert("", "end", iid=str(idx), values=(
                pa.get("date", ""),
                pa.get("fournisseur") or FOURNISSEUR_DEFAUT,
                pa.get("mois", ""),
                fmt_da(parse_nombre(pa.get("montant"))),
                pa.get("mode", ""),
                pa.get("reference", ""),
                pa.get("note", ""),
            ))
        total_ttc = round(sum(l["Total TTC (DA)"] for l in lignes), 2)
        total_paye = self.total_paye()
        self.lbl_totaux_paie.config(
            text=f"Total TTC session : {fmt_da(total_ttc)} DA  •  Total payé : {fmt_da(total_paye)} DA  •  "
                 f"Solde : {fmt_da(round(total_ttc - total_paye, 2))} DA"
        )


    def ouvrir_formulaire_paiement(self, initial=None, index=None):
        init = initial or {
            "date": datetime.date.today().strftime("%d/%m/%Y"),
            "fournisseur": "", "mois": "", "montant": "",
            "mode": MODES_PAIEMENT[0], "reference": "", "note": "",
        }
        vue = self._preparer_vue("paiement")
        self._entete_outil(vue, "💳 " + ("Modifier le paiement" if index is not None else "Nouveau paiement"))

        fournisseurs = sorted(
            ({k for k in self.grille_tarifs if k != TARIF_DEFAUT} | {str(r.get("Fournisseur") or "").strip() for r in self.resultats})
            - {"", None}
        )

        frm = ttk.Frame(vue, padding=(12, 4, 12, 4))
        frm.pack(fill="x")
        champs = [
            ("date", "Date du paiement (JJ/MM/AAAA) :"),
            ("fournisseur", "Fournisseur :"),
            ("mois", "Mois concerné (AAAA-MM, vide = non affecté) :"),
            ("montant", "Montant payé (DA) :"),
            ("mode", "Mode de paiement :"),
            ("reference", "Référence (n° chèque, virement...) :"),
            ("note", "Note :"),
        ]
        entries = {}
        for i, (cle, libelle) in enumerate(champs):
            ttk.Label(frm, text=libelle).grid(row=i, column=0, sticky="w", pady=2, padx=(0, 8))
            if cle == "fournisseur":
                w = ttk.Combobox(frm, values=fournisseurs, width=34)
                w.set(init.get("fournisseur", ""))
            elif cle == "mode":
                w = ttk.Combobox(frm, values=MODES_PAIEMENT, state="readonly", width=32)
                w.set(init.get("mode") or MODES_PAIEMENT[0])
            else:
                w = ttk.Entry(frm, width=36)
                w.insert(0, str(init.get(cle, "")))
            w.grid(row=i, column=1, sticky="w", pady=2)
            entries[cle] = w

        def valider():
            date = entries["date"].get().strip()
            if not re.fullmatch(r"\d{2}/\d{2}/\d{4}", date):
                messagebox.showwarning("Date invalide", "La date doit être au format JJ/MM/AAAA.", parent=self)
                return
            mois = entries["mois"].get().strip()
            if mois and not re.fullmatch(r"\d{4}-\d{2}", mois):
                messagebox.showwarning("Mois invalide", "Le mois concerné doit être au format AAAA-MM (ex : 2026-12) ou vide.", parent=self)
                return
            montant = parse_nombre(entries["montant"].get())
            if montant <= 0:
                messagebox.showwarning("Montant invalide", "Indiquez un montant supérieur à zéro.", parent=self)
                return
            pa = {
                "date": date,
                "fournisseur": entries["fournisseur"].get().strip() or FOURNISSEUR_DEFAUT,
                "mois": mois,
                "montant": round(montant, 2),
                "mode": entries["mode"].get(),
                "reference": entries["reference"].get().strip(),
                "note": entries["note"].get().strip(),
            }
            if index is None:
                self.paiements.append(pa)
            else:
                self.paiements[index] = pa
            self.sauvegarder_session_auto()
            self.ouvrir_suivi()

        barre = ttk.Frame(vue)
        barre.pack(fill="x", padx=12, pady=(6, 10))
        ttk.Button(barre, text="💾 Enregistrer", command=valider).pack(side="right", padx=4)
        ttk.Button(barre, text="Annuler", command=self.ouvrir_suivi).pack(side="right", padx=4)
        self._montrer_slot("paiement")

    def modifier_paiement(self):
        sel = self.tree_paie.selection()
        if not sel:
            messagebox.showinfo("Paiement", "Sélectionnez un paiement à modifier.", parent=self)
            return
        idx = int(sel[0])
        self.ouvrir_formulaire_paiement(self.paiements[idx], idx)

    def supprimer_paiement(self):
        sel = self.tree_paie.selection()
        if not sel:
            messagebox.showinfo("Paiement", "Sélectionnez un paiement à supprimer.", parent=self)
            return
        idx = int(sel[0])
        if messagebox.askyesno("Supprimer", "Supprimer ce paiement ?", parent=self):
            del self.paiements[idx]
            self.sauvegarder_session_auto()
            self.rafraichir_suivi()

    # ==========================================================
    # CALCULS FINANCIERS (DataFrames)
    # ==========================================================
    def construire_dataframes_lot(self, donnees_lot, p):
        lignes_detail = []
        for r in donnees_lot:
            pu_val = prix_unitaire(self.grille_tarifs, r.get("Fournisseur"), r.get("Dosage (kg/m³)"))
            qte_cam = parse_nombre(r.get("Qté Livrée Camion (m³)"))
            ligne = {col: r.get(col, "") for col in COLONNES}
            ligne["PU Béton HT (DA/m³)"] = pu_val
            ligne["Montant Béton HT (DA)"] = round(qte_cam * pu_val, 2)
            lignes_detail.append(ligne)

        df_detail = pd.DataFrame(lignes_detail, columns=COLONNES_DETAIL)
        if df_detail.empty:
            return df_detail, pd.DataFrame()

        tva_taux = p["tva_pct"] / 100.0
        df_valide = df_detail[df_detail["Date Livraison"].astype(str).str.contains(r"\d{2}/\d{2}/\d{4}", regex=True)]

        recap_lignes = []
        cols_grp = ["Date Livraison", "Fournisseur", "Client", "Projet"]
        for (date_jour, fourn, client_nom, projet_nom), groupe in df_valide.groupby(cols_grp, sort=False):
            nb_bons = len(groupe)
            nums = [int(x) for x in groupe["N° Bon (Camion N°)"] if str(x).isdigit()]
            max_camions = max(nums) if nums else nb_bons
            qte_dem_tot = somme_col(groupe, "Qté Demandée (m³)")
            qte_liv_max_cumul = round(float(pd.to_numeric(groupe["Qté Livrée Cumulée (m³)"], errors="coerce").fillna(0).max()), 3)
            qte_liv_somme_camions = somme_col(groupe, "Qté Livrée Camion (m³)")
            cout_beton_ht = round(float(groupe["Montant Béton HT (DA)"].sum()), 2)

            vol_ref = qte_liv_max_cumul if qte_liv_max_cumul > 0 else qte_liv_somme_camions
            if p["pompe_active"] and vol_ref > 0:
                if vol_ref <= p["seuil"]:
                    frais_pompe_ht = p["forfait"]
                else:
                    frais_pompe_ht = p["forfait"] + (vol_ref - p["seuil"]) * p["prix_sup"]
            else:
                frais_pompe_ht = 0.0
            frais_pompe_ht = round(frais_pompe_ht, 2)

            total_ht = round(cout_beton_ht + frais_pompe_ht, 2)
            montant_tva = round(total_ht * tva_taux, 2)
            total_ttc = round(total_ht + montant_tva, 2)
            dosages = sorted({str(d).strip() for d in groupe["Dosage (kg/m³)"] if str(d).strip()})

            recap_lignes.append({
                "Date de Coulage": date_jour,
                "Fournisseur": fourn,
                "Client": client_nom,
                "Projet": projet_nom,
                "Nb Bons": nb_bons,
                "Dernier N° Camion": max_camions,
                "Qté Demandée (m³)": qte_dem_tot,
                "Livré Cumul Bon (m³)": qte_liv_max_cumul,
                "Livré Somme Camions (m³)": qte_liv_somme_camions,
                "Bons en écart": int(groupe["Statut Écart"].isin(STATUTS_ALERTE).sum()),
                "Coût Béton HT (DA)": cout_beton_ht,
                "Frais Pompe HT (DA)": frais_pompe_ht,
                "Total HT (DA)": total_ht,
                nom_col_tva(p["tva_pct"]): montant_tva,
                "Total TTC (DA)": total_ttc,
                "Dosage(s) (kg/m³)": ", ".join(dosages),
            })

        return df_detail, pd.DataFrame(recap_lignes)

    # ==========================================================
    # EXPORT EXCEL
    # ==========================================================
    def nettoyer_nom_fichier(self, texte):
        return re.sub(r'[\\/*?:"<>|]', "_", texte).strip()

    def nettoyer_nom_onglet(self, texte, deja_utilises):
        # Excel interdit : \ / ? * [ ] et limite à 31 caractères
        clean = re.sub(r'[\\/*?:\[\]]', "_", str(texte)).strip()
        if not clean:
            clean = "Chantier"
        base = clean[:28]
        nom = base
        compteur = 2
        while nom.lower() in deja_utilises:
            nom = f"{base[:25]}_{compteur}"
            compteur += 1
        deja_utilises.add(nom.lower())
        return nom

    def styles_export(self):
        thin_side = Side(border_style="thin", color="CCCCCC")
        return {
            "header_fill": PatternFill(start_color="1E3A5F", end_color="1E3A5F", fill_type="solid"),
            "header_font": Font(color="FFFFFF", bold=True, size=10),
            "total_fill": PatternFill(start_color="E8EEF5", end_color="E8EEF5", fill_type="solid"),
            "total_font": Font(bold=True, size=10, color="1E3A5F"),
            "param_fill": PatternFill(start_color="FFF8DC", end_color="FFF8DC", fill_type="solid"),
            "ttc_fill": PatternFill(start_color="D9EAD3", end_color="D9EAD3", fill_type="solid"),
            "alerte_fill": PatternFill(start_color="FDE2E2", end_color="FDE2E2", fill_type="solid"),
            "border_all": Border(left=thin_side, right=thin_side, top=thin_side, bottom=thin_side),
        }

    @staticmethod
    def _entete(ws, row, styles):
        for cell in ws[row]:
            if cell.value is None:
                continue
            cell.fill = styles["header_fill"]
            cell.font = styles["header_font"]
            cell.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)

    @staticmethod
    def _largeurs(ws, maxi=30):
        for col in ws.columns:
            lens = [len(str(c.value)) for c in col if c.value is not None]
            lettre = get_column_letter(col[0].column)
            ws.column_dimensions[lettre].width = min((max(lens) if lens else 8) + 4, maxi)

    def ecrire_feuille_detail(self, writer, nom_onglet, df_detail, styles):
        df_detail.to_excel(writer, index=False, sheet_name=nom_onglet)
        ws = writer.sheets[nom_onglet]
        n = len(df_detail)

        def L(nom):
            return get_column_letter(COLONNES_DETAIL.index(nom) + 1)

        c_dem = L("Qté Demandée (m³)")
        c_liv = L("Qté Livrée Camion (m³)")
        c_ecart = L("Écart (m³)")
        c_statut = L("Statut Écart")
        c_pu = L("PU Béton HT (DA/m³)")
        c_mont = L("Montant Béton HT (DA)")

        self._entete(ws, 1, styles)
        numeros = df_detail["N° Bon (Camion N°)"].tolist() if n else []
        statuts = df_detail["Statut Écart"].tolist() if n else []
        for i in range(n):
            r = i + 2
            for cell in ws[r]:
                cell.border = styles["border_all"]
            ws[f"{c_mont}{r}"] = f"=ROUND({c_liv}{r}*{c_pu}{r},2)"
            if numeros[i] != "ERREUR":
                ws[f"{c_ecart}{r}"] = f"=ROUND({c_liv}{r}-{c_dem}{r},3)"
            if statuts[i] in STATUTS_ALERTE:
                ws[f"{c_statut}{r}"].fill = styles["alerte_fill"]
            for c in (c_dem, c_liv, c_ecart):
                ws[f"{c}{r}"].number_format = "0.00"
            for c in (c_pu, c_mont):
                ws[f"{c}{r}"].number_format = "#,##0.00"

        last_r = n + 2
        ws[f"A{last_r}"] = "TOTAL"
        for c in (c_dem, c_liv, c_ecart, c_mont):
            ws[f"{c}{last_r}"] = f"=SUM({c}2:{c}{last_r - 1})"
        for c in ["A", c_dem, c_liv, c_ecart, c_mont]:
            ws[f"{c}{last_r}"].fill = styles["total_fill"]
            ws[f"{c}{last_r}"].font = styles["total_font"]
            ws[f"{c}{last_r}"].border = styles["border_all"]
        for c in (c_dem, c_liv, c_ecart):
            ws[f"{c}{last_r}"].number_format = "0.00"
        ws[f"{c_mont}{last_r}"].number_format = "#,##0.00"

        self._largeurs(ws)
        return last_r

    def ecrire_feuille_recap(self, writer, nom_onglet, nom_onglet_detail, last_detail_row, df_recap, p, libelle_filtre, styles):
        if df_recap.empty:
            return
        df_recap.to_excel(writer, index=False, startrow=3, sheet_name=nom_onglet)
        ws = writer.sheets[nom_onglet]
        cols = list(df_recap.columns)
        ref_det = f"'{nom_onglet_detail}'"
        n_det = last_detail_row - 1

        def Lr(nom):
            return get_column_letter(cols.index(nom) + 1)

        def rng_det(nom):
            c = get_column_letter(COLONNES_DETAIL.index(nom) + 1)
            return f"{ref_det}!${c}$2:${c}${n_det}"

        vide = '&""'  # permet de matcher aussi les cellules vides

        ws["A1"] = "PARAMÈTRES :"
        ws["A1"].font = Font(bold=True, color="1E3A5F")
        ws["B1"] = "Forfait Pompe (DA)"
        ws["B2"] = p["forfait"] if p["pompe_active"] else 0
        ws["C1"] = "Seuil Pompe (m³)"
        ws["C2"] = p["seuil"]
        ws["D1"] = "Supp. Pompe (DA/m³)"
        ws["D2"] = p["prix_sup"] if p["pompe_active"] else 0
        ws["E1"] = "Taux TVA"
        ws["E2"] = p["tva_pct"] / 100.0
        ws["F1"] = "Périmètre"
        ws["F2"] = libelle_filtre

        for cell_ref in ["B1", "C1", "D1", "E1", "F1", "B2", "C2", "D2", "E2", "F2"]:
            ws[cell_ref].fill = styles["param_fill"]
            ws[cell_ref].border = styles["border_all"]
            ws[cell_ref].alignment = Alignment(horizontal="center")
        ws["B2"].number_format = "#,##0.00"
        ws["C2"].number_format = "0.00"
        ws["D2"].number_format = "#,##0.00"
        ws["E2"].number_format = "0.0%"

        self._entete(ws, 4, styles)

        start_r = 5
        end_r = start_r + len(df_recap) - 1

        c_date, c_fourn, c_cli, c_proj = Lr("Date de Coulage"), Lr("Fournisseur"), Lr("Client"), Lr("Projet")
        c_liv_cum, c_liv_som = Lr("Livré Cumul Bon (m³)"), Lr("Livré Somme Camions (m³)")
        c_cout, c_pompe, c_ht = Lr("Coût Béton HT (DA)"), Lr("Frais Pompe HT (DA)"), Lr("Total HT (DA)")
        c_tva, c_ttc = Lr(nom_col_tva(p["tva_pct"])), Lr("Total TTC (DA)")

        for r in range(start_r, end_r + 1):
            for cell in ws[r]:
                cell.border = styles["border_all"]

            ws[f"{c_cout}{r}"] = (
                f"=SUMIFS({rng_det('Montant Béton HT (DA)')},"
                f"{rng_det('Date Livraison')},{c_date}{r}{vide},"
                f"{rng_det('Fournisseur')},{c_fourn}{r}{vide},"
                f"{rng_det('Client')},{c_cli}{r}{vide},"
                f"{rng_det('Projet')},{c_proj}{r}{vide})"
            )

            if p["pompe_active"]:
                vol = f"IF({c_liv_cum}{r}>0,{c_liv_cum}{r},{c_liv_som}{r})"
                ws[f"{c_pompe}{r}"] = f"=IF({vol}>0,IF({vol}<=$C$2,$B$2,$B$2+({vol}-$C$2)*$D$2),0)"
            else:
                ws[f"{c_pompe}{r}"] = 0

            ws[f"{c_ht}{r}"] = f"=ROUND({c_cout}{r}+{c_pompe}{r},2)"
            ws[f"{c_tva}{r}"] = f"=ROUND({c_ht}{r}*$E$2,2)"
            ws[f"{c_ttc}{r}"] = f"=ROUND({c_ht}{r}+{c_tva}{r},2)"

            for c_vol in [Lr("Qté Demandée (m³)"), c_liv_cum, c_liv_som]:
                ws[f"{c_vol}{r}"].number_format = "0.00"
            for c_da in [c_cout, c_pompe, c_ht, c_tva, c_ttc]:
                ws[f"{c_da}{r}"].number_format = "#,##0.00"
            ws[f"{c_ttc}{r}"].fill = styles["ttc_fill"]
            ws[f"{c_ttc}{r}"].font = Font(bold=True)

        last2 = end_r + 1
        ws[f"A{last2}"] = "TOTAL GÉNÉRAL"
        for nom in ["Nb Bons", "Qté Demandée (m³)", "Livré Cumul Bon (m³)", "Livré Somme Camions (m³)",
                    "Bons en écart", "Coût Béton HT (DA)", "Frais Pompe HT (DA)", "Total HT (DA)",
                    nom_col_tva(p["tva_pct"]), "Total TTC (DA)"]:
            c = Lr(nom)
            ws[f"{c}{last2}"] = f"=SUM({c}{start_r}:{c}{end_r})"
            ws[f"{c}{last2}"].number_format = "#,##0.00"
        for i in range(1, len(cols) + 1):
            cell = ws.cell(row=last2, column=i)
            cell.fill = styles["total_fill"]
            cell.font = styles["total_font"]
            cell.border = styles["border_all"]

        self._largeurs(ws, 32)

    def ecrire_feuille_paiements(self, writer, nom_onglet, styles):
        lignes = []
        for pa in self.paiements:
            lignes.append({
                "Date paiement": pa.get("date", ""),
                "Fournisseur": pa.get("fournisseur") or FOURNISSEUR_DEFAUT,
                "Mois concerné": pa.get("mois", ""),
                "Montant (DA)": round(parse_nombre(pa.get("montant")), 2),
                "Mode": pa.get("mode", ""),
                "Référence": pa.get("reference", ""),
                "Note": pa.get("note", ""),
            })
        df = pd.DataFrame(lignes, columns=COLONNES_PAIEMENT)
        df.to_excel(writer, index=False, sheet_name=nom_onglet)
        ws = writer.sheets[nom_onglet]
        self._entete(ws, 1, styles)
        for r in range(2, len(df) + 2):
            for cell in ws[r]:
                cell.border = styles["border_all"]
            ws[f"D{r}"].number_format = "#,##0.00"
        self._largeurs(ws, 34)

    def ecrire_feuille_mensuelle(self, writer, nom_onglet, nom_paiements, p, styles):
        lignes = self.calculer_recap_mensuel(p)
        df = pd.DataFrame([{
            "Mois": l["Mois"], "Fournisseur": l["Fournisseur"], "Nb Bons": l["Nb Bons"],
            "m³ livrés": l["m³ livrés"], "Total HT (DA)": l["Total HT (DA)"], "TVA (DA)": l["TVA (DA)"],
            "Total TTC (DA)": l["Total TTC (DA)"], "Bons en écart": l["Bons en écart"],
            "Payé (DA)": 0.0, "Solde (DA)": 0.0,
        } for l in lignes], columns=COLONNES_MENSUEL)
        df.to_excel(writer, index=False, sheet_name=nom_onglet)
        ws = writer.sheets[nom_onglet]
        self._entete(ws, 1, styles)

        n = len(lignes)
        fin = max(n + 1, 2)
        pr = f"'{nom_paiements}'"
        for i in range(2, n + 2):
            ws[f"I{i}"] = (f"=SUMIFS({pr}!$D$2:$D$5000,{pr}!$C$2:$C$5000,A{i}&\"\","
                           f"{pr}!$B$2:$B$5000,B{i}&\"\")")
            ws[f"J{i}"] = f"=ROUND(G{i}-I{i},2)"
            for cell in ws[i]:
                cell.border = styles["border_all"]
            for c in ["D"]:
                ws[f"{c}{i}"].number_format = "0.00"
            for c in ["E", "F", "G", "I", "J"]:
                ws[f"{c}{i}"].number_format = "#,##0.00"
            ws[f"J{i}"].fill = styles["ttc_fill"]

        last = n + 2
        ws[f"A{last}"] = "TOTAL"
        for c in ["C", "D", "E", "F", "G", "H", "I", "J"]:
            ws[f"{c}{last}"] = f"=SUM({c}2:{c}{fin})"
            ws[f"{c}{last}"].number_format = "#,##0.00"
        for i in range(1, len(COLONNES_MENSUEL) + 1):
            cell = ws.cell(row=last, column=i)
            cell.fill = styles["total_fill"]
            cell.font = styles["total_font"]
            cell.border = styles["border_all"]

        # Solde global par fournisseur (toutes périodes)
        fournisseurs = sorted({l["Fournisseur"] for l in lignes} | {
            str(pa.get("fournisseur") or "").strip() or FOURNISSEUR_DEFAUT for pa in self.paiements
        })
        debut = last + 3
        ws[f"A{debut - 1}"] = "SOLDE GLOBAL PAR FOURNISSEUR (toutes périodes, paiements non affectés inclus)"
        ws[f"A{debut - 1}"].font = Font(bold=True, color="1E3A5F")
        for j, titre in enumerate(["Fournisseur", "Total TTC (DA)", "Payé total (DA)", "Solde global (DA)"]):
            ws.cell(row=debut, column=j + 1, value=titre)
        self._entete(ws, debut, styles)
        for k, f in enumerate(fournisseurs):
            r = debut + 1 + k
            ws[f"A{r}"] = f
            ws[f"B{r}"] = f"=SUMIFS($G$2:$G${fin},$B$2:$B${fin},A{r}&\"\")"
            ws[f"C{r}"] = f"=SUMIFS({pr}!$D$2:$D$5000,{pr}!$B$2:$B$5000,A{r}&\"\")"
            ws[f"D{r}"] = f"=ROUND(B{r}-C{r},2)"
            for c in ["B", "C", "D"]:
                ws[f"{c}{r}"].number_format = "#,##0.00"
            for c in ["A", "B", "C", "D"]:
                ws[f"{c}{r}"].border = styles["border_all"]

        self._largeurs(ws, 30)

    def ecrire_feuille_alertes(self, writer, nom_onglet, p, styles):
        alertes = [r for r in self.resultats if est_en_alerte(r)]
        cols = ["Fichier", "Date Livraison", "N° Bon (Camion N°)", "Fournisseur", "Client", "Projet",
                "Qté Demandée (m³)", "Qté Livrée Camion (m³)", "Écart (m³)", "Statut Écart"]
        df = pd.DataFrame([{c: r.get(c) for c in cols} for r in alertes], columns=cols)
        df.to_excel(writer, index=False, startrow=2, sheet_name=nom_onglet)
        ws = writer.sheets[nom_onglet]
        ws["A1"] = (f"Écarts Demandé vs Livré — tolérance ±{p['tolerance']:g} % — session complète — "
                    f"{len(alertes)} bon(s) concerné(s)")
        ws["A1"].font = Font(bold=True, color="1E3A5F")
        self._entete(ws, 3, styles)
        if not alertes:
            ws["A4"] = "Aucun écart détecté."
        for i in range(len(alertes)):
            r = i + 4
            for cell in ws[r]:
                cell.border = styles["border_all"]
            ws[f"H{r}"].number_format = "0.00"
            ws[f"I{r}"].number_format = "+0.00;-0.00;0.00"
            ws[f"J{r}"].fill = styles["alerte_fill"]
        self._largeurs(ws, 30)

    def ecrire_feuille_consommation(self, writer, nom_onglet, donnees_export, p, styles):
        """Feuille de consommation inspirée du modèle CSV fourni, avec synthèse par journée/dosage."""
        df_detail, df_recap = self.construire_dataframes_lot(donnees_export, p)
        groupes = {}
        for _, r in df_detail.iterrows():
            if str(r.get("N° Bon (Camion N°)") or "") == "ERREUR":
                continue
            volume = parse_nombre(r.get("Qté Livrée Camion (m³)"))
            if volume <= 0:
                continue
            dosage = normaliser_dosage(r.get("Dosage (kg/m³)"))
            projet = str(r.get("Projet") or "Non renseigné").strip() or "Non renseigné"
            client = str(r.get("Client") or "Non renseigné").strip() or "Non renseigné"
            fournisseur = str(r.get("Fournisseur") or FOURNISSEUR_DEFAUT).strip() or FOURNISSEUR_DEFAUT
            date_txt = str(r.get("Date Livraison") or "").strip()
            key = (projet, client, fournisseur, date_txt, dosage)
            item = groupes.setdefault(key, {"volume": 0.0, "pu": parse_nombre(r.get("PU Béton HT (DA/m³)")), "nb": 0})
            item["volume"] += volume
            item["nb"] += 1

        lignes = []
        for (projet, client, fournisseur, date_txt, dosage), vals in groupes.items():
            try:
                date_val = datetime.datetime.strptime(date_txt, "%d/%m/%Y").date()
            except (TypeError, ValueError):
                date_val = date_txt
            dosage_type = f"{dosage}KG/M3" if dosage else "DOSAGE NON RENSEIGNÉ"
            lignes.append({
                "PROJET": projet,
                "DESIGNATION": f"Béton prêt à l'emploi — dosage {dosage or 'non renseigné'} kg/m³",
                "Ilot": "", "Bloc": "", "TYPE": dosage_type,
                "DATE": date_val, "UN": "M3", "Qté": round(vals["volume"], 3),
                "PRIX U": vals["pu"], "FOURNISSEUR": fournisseur, "CLIENT": client,
                "NB BONS": vals["nb"], "_kind": "BETON",
            })

        # Ventilation transparente des frais de pompe selon les paramètres de l'application:
        # forfait minimum (U) + supplément uniquement au-delà du seuil inclus (M3).
        if p.get("pompe_active") and not df_recap.empty:
            for _, r in df_recap.iterrows():
                volume_ref = parse_nombre(r.get("Livré Cumul Bon (m³)"))
                if volume_ref <= 0:
                    volume_ref = parse_nombre(r.get("Livré Somme Camions (m³)"))
                if volume_ref <= 0:
                    continue
                projet = str(r.get("Projet") or "Non renseigné").strip() or "Non renseigné"
                client = str(r.get("Client") or "Non renseigné").strip() or "Non renseigné"
                fournisseur = str(r.get("Fournisseur") or FOURNISSEUR_DEFAUT).strip() or FOURNISSEUR_DEFAUT
                date_txt = str(r.get("Date de Coulage") or "").strip()
                try:
                    date_val = datetime.datetime.strptime(date_txt, "%d/%m/%Y").date()
                except (TypeError, ValueError):
                    date_val = date_txt
                forfait = parse_nombre(p.get("forfait"))
                if forfait > 0:
                    lignes.append({
                        "PROJET": projet, "DESIGNATION": "Pompe à béton — forfait",
                        "Ilot": "", "Bloc": "", "TYPE": "POMPE",
                        "DATE": date_val, "UN": "U", "Qté": 1,
                        "PRIX U": forfait, "FOURNISSEUR": fournisseur, "CLIENT": client,
                        "NB BONS": "", "_kind": "POMPE",
                    })
                surplus = max(0.0, volume_ref - parse_nombre(p.get("seuil")))
                prix_sup = parse_nombre(p.get("prix_sup"))
                if surplus > 0 and prix_sup > 0:
                    lignes.append({
                        "PROJET": projet, "DESIGNATION": "Pompe à béton — supplément au-delà du seuil inclus",
                        "Ilot": "", "Bloc": "", "TYPE": "POMPE",
                        "DATE": date_val, "UN": "M3", "Qté": round(surplus, 3),
                        "PRIX U": prix_sup, "FOURNISSEUR": fournisseur, "CLIENT": client,
                        "NB BONS": "", "_kind": "POMPE",
                    })

        lignes.sort(key=lambda x: (str(x["DATE"]), x["PROJET"], x["DATE"], x["TYPE"], x["FOURNISSEUR"]))
        colonnes = ["PROJET", "DESIGNATION", "Ilot", "Bloc", "TYPE", "DATE", "UN", "Qté",
                    "PRIX U", "TOTAL", "FOURNISSEUR", "CLIENT", "NB BONS"]
        ws = writer.book.create_sheet(nom_onglet)
        projets = sorted({x["PROJET"] for x in lignes if x["_kind"] == "BETON"})
        nom_projet = projets[0] if len(projets) == 1 else ("Plusieurs projets" if projets else "Non renseigné")
        ws.merge_cells(start_row=1, start_column=1, end_row=1, end_column=len(colonnes))
        ws.cell(1, 1, f"PROJET : {nom_projet}")
        ws.cell(1, 1).font = Font(bold=True, size=12, color="1E3A5F")
        ws.merge_cells(start_row=2, start_column=1, end_row=2, end_column=len(colonnes))
        ws.cell(2, 1, f"Gestion de Béton {VERSION} — Diraf Architecture")
        ws.cell(2, 1).font = Font(italic=True, size=9, color="718087")
        ws.merge_cells(start_row=3, start_column=1, end_row=3, end_column=len(colonnes))
        ws.cell(3, 1, "CONSOMMATION DE BÉTON — synthèse des bons extraits")
        ws.cell(3, 1).font = Font(bold=True, size=14, color="1E3A5F")
        ws.merge_cells(start_row=4, start_column=1, end_row=4, end_column=len(colonnes))
        ws.cell(4, 1, "Ilot/Bloc non renseignés lorsqu'ils ne figurent pas dans les données extraites. Les bons unitaires sont dans l'onglet Detail_Global.")
        ws.cell(4, 1).font = Font(italic=True, color="607080", size=9)
        row_header = 6
        for col_idx, name in enumerate(colonnes, start=1):
            ws.cell(row_header, col_idx, name)
        self._entete(ws, row_header, styles)
        ws.row_dimensions[row_header].height = 30

        first_data = row_header + 1
        row_types = {}
        for offset, item in enumerate(lignes):
            row = first_data + offset
            row_types[row] = item["_kind"]
            for col_idx, name in enumerate(colonnes, start=1):
                if name == "TOTAL":
                    continue
                ws.cell(row, col_idx, item.get(name, ""))
            ws.cell(row, 10, f"=ROUND(H{row}*I{row},2)")
            for cell in ws[row]:
                cell.border = styles["border_all"]
            if isinstance(item["DATE"], datetime.date):
                ws.cell(row, 6).number_format = "dd/mm/yyyy"
            ws.cell(row, 8).number_format = "#,##0.000"
            ws.cell(row, 9).number_format = "#,##0.00"
            ws.cell(row, 10).number_format = "#,##0.00"
            if item["_kind"] == "POMPE":
                for cell in ws[row]:
                    cell.fill = styles["param_fill"]

        last_data = first_data + len(lignes) - 1
        total_row = last_data + 1 if lignes else first_data
        ws.cell(total_row, 1, "TOTAL DES LIGNES HT")
        ws.cell(total_row, 10, f"=SUM(J{first_data}:J{last_data})" if lignes else "=0")
        for c in range(1, len(colonnes) + 1):
            cell = ws.cell(total_row, c)
            cell.fill = styles["total_fill"]
            cell.font = styles["total_font"]
            cell.border = styles["border_all"]
        ws.cell(total_row, 10).number_format = "#,##0.00"

        recap_row = total_row + 3
        beton_rows = [r for r, kind in row_types.items() if kind == "BETON"]
        pompe_rows = [r for r, kind in row_types.items() if kind == "POMPE"]
        def formule_somme(liste):
            return "=" + "+".join(f"J{r}" for r in liste) if liste else "=0"
        recap_items = [
            ("Béton HT (DA)", formule_somme(beton_rows)),
            ("Pompe HT (DA)", formule_somme(pompe_rows)),
            ("Total général HT (DA)", f"=B{recap_row}+B{recap_row+1}"),
            (f"TVA {p['tva_pct']:g}% (DA)", f"=ROUND(B{recap_row+2}*{p['tva_pct']}/100,2)"),
            ("Total général TTC (DA)", f"=B{recap_row+2}+B{recap_row+3}"),
        ]
        for i, (label, formula) in enumerate(recap_items):
            rr = recap_row + i
            ws.cell(rr, 1, label)
            ws.cell(rr, 2, formula)
            ws.cell(rr, 1).border = styles["border_all"]
            ws.cell(rr, 2).border = styles["border_all"]
            ws.cell(rr, 2).number_format = "#,##0.00"
            if i in (2, 4):
                ws.cell(rr, 1).fill = styles["total_fill"]
                ws.cell(rr, 2).fill = styles["ttc_fill"] if i == 4 else styles["total_fill"]
                ws.cell(rr, 1).font = styles["total_font"]
                ws.cell(rr, 2).font = styles["total_font"]

        ws.freeze_panes = "A7"
        if lignes:
            ws.auto_filter.ref = f"A{row_header}:M{last_data}"
        ws.sheet_view.showGridLines = False
        ws.page_setup.orientation = "landscape"
        ws.page_setup.fitToWidth = 1
        ws.sheet_properties.pageSetUpPr.fitToPage = True
        self._largeurs(ws, 36)
        ws.column_dimensions["B"].width = 48
        ws.column_dimensions["K"].width = 24
        ws.column_dimensions["L"].width = 24

    def exporter_excel(self, multi_onglets=False):
        donnees_export = list(self.resultats_affiches)
        if not donnees_export:
            messagebox.showwarning("Vide", "Aucune donnée à exporter (vérifiez les filtres).")
            return

        self.sauvegarder_silencieux()
        self.sauvegarder_session_auto()

        p = self.lire_parametres()
        styles = self.styles_export()

        prefixe = "MultiOnglets_Chantiers" if multi_onglets else "Decompte"
        parties_nom = [prefixe]
        if self.combo_client.get() != "Tous les clients":
            parties_nom.append(self.nettoyer_nom_fichier(self.combo_client.get()))
        if self.combo_projet.get() != "Tous les projets":
            parties_nom.append(self.nettoyer_nom_fichier(self.combo_projet.get()))
        if len(parties_nom) == 1 and self.dossier_selectionne:
            nom_dossier = os.path.basename(self.dossier_selectionne)
            if nom_dossier:
                parties_nom.append(self.nettoyer_nom_fichier(nom_dossier))
        nom_defaut = "_".join(parties_nom) + ".xlsx"

        fichier_sortie = filedialog.asksaveasfilename(
            defaultextension=".xlsx",
            filetypes=[("Fichier Excel", "*.xlsx")],
            initialdir=self.dossier_selectionne or os.getcwd(),
            initialfile=nom_defaut
        )
        if not fichier_sortie:
            return

        with pd.ExcelWriter(fichier_sortie, engine="openpyxl") as writer:
            # Excel recalcule immédiatement les cellules calculées à l'ouverture du classeur.
            writer.book.calculation.fullCalcOnLoad = True
            writer.book.calculation.forceFullCalc = True
            writer.book.calculation.calcMode = "auto"
            writer.book.properties.title = f"Gestion de Béton {VERSION}"
            writer.book.properties.creator = "Diraf Architecture"
            writer.book.properties.subject = "Bons de livraison et consommation de béton"
            onglets = set()
            nom_det_g = self.nettoyer_nom_onglet("Detail_Global", onglets)
            nom_rec_g = self.nettoyer_nom_onglet("Synthese_Globale", onglets)
            nom_mens = self.nettoyer_nom_onglet("Recap_Mensuel", onglets)
            nom_pai = self.nettoyer_nom_onglet("Paiements", onglets)
            nom_alt = self.nettoyer_nom_onglet("Alertes_Ecarts", onglets)
            nom_conso = self.nettoyer_nom_onglet("Consommation_Beton", onglets)

            # 1. Détail, synthèse et consommation selon le modèle fourni
            df_det_g, df_rec_g = self.construire_dataframes_lot(donnees_export, p)
            last_glob = self.ecrire_feuille_detail(writer, nom_det_g, df_det_g, styles)
            self.ecrire_feuille_recap(
                writer, nom_rec_g, nom_det_g, last_glob, df_rec_g, p,
                f"{self.combo_client.get()} | {self.combo_projet.get()} | {self.combo_fournisseur.get()}", styles
            )
            self.ecrire_feuille_consommation(writer, nom_conso, donnees_export, p, styles)

            # 2. Onglets transverses (session complète)
            self.ecrire_feuille_mensuelle(writer, nom_mens, nom_pai, p, styles)
            self.ecrire_feuille_paiements(writer, nom_pai, styles)
            self.ecrire_feuille_alertes(writer, nom_alt, p, styles)

            # 3. Multi-onglets : 1 détail + 1 récap par projet
            if multi_onglets:
                groupes_projets = {}
                for r in donnees_export:
                    proj = str(r.get("Projet") or "").strip() or "Sans_Projet"
                    groupes_projets.setdefault(proj, []).append(r)

                for proj_nom, lot_proj in sorted(groupes_projets.items()):
                    df_det_p, df_rec_p = self.construire_dataframes_lot(lot_proj, p)
                    nom_det_p = self.nettoyer_nom_onglet(f"Det_{proj_nom}", onglets)
                    nom_rec_p = self.nettoyer_nom_onglet(f"Recap_{proj_nom}", onglets)
                    last_p = self.ecrire_feuille_detail(writer, nom_det_p, df_det_p, styles)
                    self.ecrire_feuille_recap(
                        writer, nom_rec_p, nom_det_p, last_p, df_rec_p, p,
                        f"Projet : {proj_nom}", styles
                    )

        messagebox.showinfo(
            "Export réussi",
            f"Classeur Excel généré avec succès :\n{fichier_sortie}"
        )


if __name__ == "__main__":
    app = ExtracteurBonsProApp()
    app.mainloop()
