"""
Gestionnaire de bons de livraison béton — version web (FastAPI).

Lancement :  uvicorn app:app --host 0.0.0.0 --port 8000
"""
import os
import re
import json
import math
import time
import uuid
import queue
import hashlib
import hmac
import secrets
import threading
import datetime
from concurrent.futures import ThreadPoolExecutor, as_completed

import pandas as pd
from fastapi import FastAPI, File, HTTPException, Request, UploadFile
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse, Response
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel

import moteur as mt

core = mt.core
NOM_APPLICATION = "Gestionnaire de bons de livraison béton"
HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.environ.get("EXTRACTEUR_DATA") or os.path.join(HERE, "data")
UPLOADS = os.path.join(DATA, "uploads")
EXPORTS = os.path.join(DATA, "exports")
SESSION_FILE = os.path.join(DATA, "session_web.json")
CONFIG_FILE = os.path.join(DATA, "config_web.json")
for _d in (DATA, UPLOADS, EXPORTS):
    os.makedirs(_d, exist_ok=True)

EXTS_IMAGES = (".jpg", ".jpeg", ".png", ".bmp", ".webp", ".tif", ".tiff")
PAUSE_SEC = core.PAUSE_GRATUITE_SEC          # pause après chaque image, par clé (quota gratuit)
PAUSE_QUOTA_SEC = 35                         # pause d'une clé qui a atteint son quota (429)
CHAMPS_BON = {
    "Date Livraison", "N° Bon (Camion N°)", "Chauffeur", "Immatriculation", "Heure Sortie",
    "Qté Demandée (m³)", "Qté Livrée Cumulée (m³)", "Dosage (kg/m³)", "Fournisseur", "Client", "Projet",
}

app = FastAPI(title=NOM_APPLICATION)
M = mt.Moteur()
VERROU = threading.Lock()
VERROU_COMPTEUR = threading.Lock()
JOB = {"actif": False, "total": 0, "traite": 0, "message": "", "erreur": None, "arret": False,
       "en_cours": 0, "fichier": "", "debut": 0.0, "nb_cles": 0, "durees": []}
CONFIG = {"api_keys": [], "mdp": ""}   # clés API Gemini et mot de passe haché
SESSIONS = {}                          # jeton -> échéance (timestamp)
ECHECS = {"n": 0, "bloque": 0.0}       # tentatives de connexion échouées
STATS = {"moy_ocr": 8.0}               # durée moyenne d'une lecture OCR (s), mesurée


# ----------------------------------------------------------------------
# Persistance
# ----------------------------------------------------------------------
def sauver_session():
    with open(SESSION_FILE, "w", encoding="utf-8") as f:
        json.dump(payload_session(), f, ensure_ascii=False, indent=2)


def payload_session():
    return {
        "version": core.VERSION,
        "parametres": {
            "pompe_active": M.params["pompe_active"],
            "forfait_pompe": M.params["forfait"],
            "seuil_pompe": M.params["seuil"],
            "prix_sup_pompe": M.params["prix_sup"],
            "tva_pct": M.params["tva_pct"],
            "tolerance_ecart_pct": M.params["tolerance"],
        },
        "grille_tarifs": M.grille_tarifs,
        "paiements": M.paiements,
        "resultats": M.resultats,
    }


def charger_session_fichier():
    if os.path.exists(SESSION_FILE):
        try:
            with open(SESSION_FILE, "r", encoding="utf-8") as f:
                appliquer_session(json.load(f))
        except Exception:
            pass
    if os.path.exists(CONFIG_FILE):
        try:
            with open(CONFIG_FILE, "r", encoding="utf-8") as f:
                cfg = json.load(f)
            cles = cfg.get("api_keys") or []
            if not cles and cfg.get("api_key"):           # ancien format : une seule clé
                cles = [cfg.get("api_key")]
            CONFIG["api_keys"] = [str(k).strip() for k in cles if str(k).strip()]
            CONFIG["mdp"] = cfg.get("mdp", "")
        except Exception:
            pass


def appliquer_session(payload):
    """Accepte le format web et le format de session de la version bureau."""
    if isinstance(payload, list):
        resultats, params, grille, paiements = payload, {}, None, None
    elif isinstance(payload, dict):
        resultats = payload.get("resultats", [])
        params = payload.get("parametres", {}) or {}
        grille = payload.get("grille_tarifs")
        if grille is None and "pu_dosages" in params:
            grille = {core.TARIF_DEFAUT: params["pu_dosages"]}
        paiements = payload.get("paiements", [])
    else:
        raise ValueError("Format de session non reconnu")

    def num(cle, defaut):
        if cle in params:
            return core.parse_nombre(params[cle]) or defaut
        return defaut

    M.params = {
        "pompe_active": bool(params.get("pompe_active", True)),
        "forfait": num("forfait_pompe", 20000.0),
        "seuil": num("seuil_pompe", 40.0),
        "prix_sup": num("prix_sup_pompe", 500.0),
        "tva_pct": num("tva_pct", 19.0),
        "tolerance": num("tolerance_ecart_pct", 5.0),
    }
    if grille is not None:
        M.grille_tarifs = core.normaliser_grille(grille)
    M.paiements = [attribuer_id_paiement(dict(p)) for p in (paiements or []) if isinstance(p, dict)]
    M.resultats = [attribuer_id_bon(core.normaliser_ligne(dict(r))) for r in resultats if isinstance(r, dict)]
    M.recalculer()


def attribuer_id_bon(ligne):
    ligne.setdefault("_id", uuid.uuid4().hex[:10])
    return ligne


def attribuer_id_paiement(pa):
    pa.setdefault("_id", uuid.uuid4().hex[:10])
    return pa


def sauver_config():
    with open(CONFIG_FILE, "w", encoding="utf-8") as f:
        json.dump({"api_keys": CONFIG["api_keys"], "mdp": CONFIG["mdp"]}, f)
    try:
        os.chmod(CONFIG_FILE, 0o600)
    except OSError:
        pass


charger_session_fichier()


# ----------------------------------------------------------------------
# Lecture de l'état (pour l'interface)
# ----------------------------------------------------------------------
def masquer(cle):
    """Une clé n'est jamais renvoyée en entier au navigateur."""
    return "•••• " + cle[-4:] if len(cle) > 4 else "••••"


def bons_valides():
    return [r for r in M.resultats if r.get("N° Bon (Camion N°)") != "ERREUR"]


def filtrer(client=None, projet=None, fournisseur=None, date=None, ecarts=False):
    res = []
    for r in M.resultats:
        if client and str(r.get("Client") or "").strip() != client:
            continue
        if projet and str(r.get("Projet") or "").strip() != projet:
            continue
        if fournisseur and str(r.get("Fournisseur") or "").strip() != fournisseur:
            continue
        if date and str(r.get("Date Livraison") or "").strip() != date:
            continue
        if ecarts and not core.est_en_alerte(r):
            continue
        res.append(r)
    return res


def etat():
    p = M.lire_parametres()
    det, rec = M.construire_dataframes_lot(bons_valides(), p)
    recap = json.loads(rec.to_json(orient="records", force_ascii=False)) if not rec.empty else []
    mensuel = M.calculer_recap_mensuel(p)
    for l in mensuel:
        l["Payé (DA)"] = M.total_paye(l["Mois"], l["Fournisseur"])
        l["Solde (DA)"] = round(l["Total TTC (DA)"] - l["Payé (DA)"], 2)

    ttc = round(float(rec["Total TTC (DA)"].sum()), 2) if not rec.empty else 0.0
    vol = round(sum(core.parse_nombre(r.get("Qté Livrée Camion (m³)")) for r in bons_valides()), 2)
    paye = M.total_paye()
    kpis = {
        "bons": len(M.resultats),
        "erreurs": len(M.resultats) - len(bons_valides()),
        "volume": vol,
        "ttc": ttc,
        "paye": paye,
        "solde": round(ttc - paye, 2),
        "ecarts": sum(1 for r in M.resultats if core.est_en_alerte(r)),
        "tolerance": M.lire_tolerance(),
    }

    def uniques(col):
        return sorted({str(r.get(col) or "").strip() for r in M.resultats} - {""})

    dates = sorted(uniques("Date Livraison"), key=lambda d: core.date_iso(d) or d)
    options = {
        "clients": uniques("Client"),
        "projets": uniques("Projet"),
        "fournisseurs": uniques("Fournisseur"),
        "dates": dates,
    }
    fournisseurs_grille = [k for k in M.grille_tarifs if k != core.TARIF_DEFAUT]
    return {
        "bons": M.resultats,
        "paiements": M.paiements,
        "grille": M.grille_tarifs,
        "dosages": core.DOSAGES,
        "fournisseurs_grille": fournisseurs_grille,
        "parametres": {
            "pompe_active": M.params["pompe_active"],
            "forfait": M.params["forfait"],
            "seuil": M.params["seuil"],
            "prix_sup": M.params["prix_sup"],
            "tva_pct": M.params["tva_pct"],
            "tolerance": M.params["tolerance"],
            "nb_cles": len(CONFIG["api_keys"]),
            "cles_masquees": [masquer(k) for k in CONFIG["api_keys"]],
        },
        "kpis": kpis,
        "options": options,
        "recap": recap,
        "mensuel": mensuel,
        "job": infos_job(),
    }


def valider_paiement(d):
    date = str(d.get("date", "")).strip()
    if not re.fullmatch(r"\d{2}/\d{2}/\d{4}", date):
        raise HTTPException(400, "La date doit être au format JJ/MM/AAAA.")
    mois = str(d.get("mois", "") or "").strip()
    if mois and not re.fullmatch(r"\d{4}-\d{2}", mois):
        raise HTTPException(400, "Le mois concerné doit être au format AAAA-MM ou vide.")
    montant = core.parse_nombre(d.get("montant"))
    if montant <= 0:
        raise HTTPException(400, "Indiquez un montant supérieur à zéro.")
    return {
        "date": date,
        "fournisseur": str(d.get("fournisseur", "") or "").strip() or core.FOURNISSEUR_DEFAUT,
        "mois": mois,
        "montant": round(montant, 2),
        "mode": str(d.get("mode", "") or ""),
        "reference": str(d.get("reference", "") or "").strip(),
        "note": str(d.get("note", "") or "").strip(),
    }


# ----------------------------------------------------------------------
# Avancement, estimation et extraction (plusieurs clés en parallèle)
# ----------------------------------------------------------------------
def estimer(n, nb_cles=None):
    """Durée estimée (s) : chaque clé traite une image à la fois, puis fait sa pause."""
    k = max(1, nb_cles or len(CONFIG["api_keys"]) or 1)
    cycle = STATS["moy_ocr"] + PAUSE_SEC
    return int(round(math.ceil(n / k) * cycle))


def infos_job():
    """État d'avancement exposé à l'interface : pourcentage, temps restant et écoulé."""
    total, traite = JOB["total"], JOB["traite"]
    fraction = min(total, traite + 0.5 * JOB["en_cours"])
    pct = min(100, int(fraction / total * 100)) if total else 0
    if JOB["actif"]:
        pct = min(pct, 99)
    restants = max(0, total - traite)
    k = max(1, JOB["nb_cles"] or 1)
    cycle = STATS["moy_ocr"] + PAUSE_SEC
    eta = math.ceil(restants / k) * cycle if restants else 0
    eta = max(0.0, eta) if JOB["actif"] else 0.0
    ecoule = int(time.time() - JOB["debut"]) if JOB["actif"] and JOB.get("debut") else 0
    return {
        "actif": JOB["actif"], "total": total, "traite": traite, "message": JOB["message"],
        "erreur": JOB["erreur"], "arret": JOB["arret"], "en_cours": JOB["en_cours"],
        "fichier": JOB["fichier"], "nb_cles": JOB["nb_cles"],
        "pourcentage": pct, "eta_sec": int(round(eta)), "ecoule_sec": ecoule,
        "moy_ocr": round(STATS["moy_ocr"], 1), "pause_sec": round(PAUSE_SEC, 1),
    }


def ajuster_en_cours(delta):
    with VERROU_COMPTEUR:
        JOB["en_cours"] = max(0, JOB["en_cours"] + delta)


def tache_extraction(chemins, cles):
    """Une clé = une requête à la fois. Erreur de quota : pause puis rotation vers une clé libre."""
    try:
        clients = {}
        pool = queue.Queue()
        for cle in cles:
            clients[cle] = core.genai.Client(api_key=cle)
            pool.put(cle)
        try:
            M.modele_actif = M.trouver_modele_disponible(clients[cles[0]])
        except Exception:
            M.modele_actif = core.MODELES_GRATUITS[0]
        total = len(chemins)
        JOB["message"] = f"Extraction de {total} image(s) avec {len(cles)} clé(s) API [{M.modele_actif}]"

        def traiter(chemin):
            dernier_err = "Erreur inconnue"
            for _ in range(max(2, len(cles) * 2)):
                if JOB["arret"]:
                    return None
                cle = pool.get()
                ajuster_en_cours(+1)
                try:
                    t0 = time.time()
                    data = M.analyser_avec_gemini(clients[cle], chemin)
                    duree = time.time() - t0
                    ligne = M.ligne_depuis_extraction(chemin, data)
                    time.sleep(PAUSE_SEC)                 # la clé reste occupée pendant sa pause
                    return ligne, duree
                except Exception as e:
                    dernier_err = str(e)
                    if "429" in dernier_err or "RESOURCE_EXHAUSTED" in dernier_err:
                        JOB["message"] = (f"Quota atteint pour une clé : pause {PAUSE_QUOTA_SEC} s "
                                          f"puis rotation automatique ({os.path.basename(chemin)})")
                        time.sleep(PAUSE_QUOTA_SEC)
                    else:
                        time.sleep(1)
                finally:
                    pool.put(cle)
                    ajuster_en_cours(-1)
                if JOB["arret"]:
                    return None
            return M.ligne_erreur_extraction(chemin, dernier_err), None

        with ThreadPoolExecutor(max_workers=min(len(cles), total)) as executeur:
            futurs = {executeur.submit(traiter, c): c for c in chemins}
            for futur in as_completed(futurs):
                try:
                    res = futur.result()
                except Exception as e:
                    res = (M.ligne_erreur_extraction(futurs[futur], e), None)
                if res is None:          # arrêt demandé
                    continue
                ligne, duree = res
                if duree is not None:
                    JOB["durees"].append(duree)
                    recentes = JOB["durees"][-20:]
                    STATS["moy_ocr"] = round(sum(recentes) / len(recentes), 1)
                with VERROU:
                    M.resultats.append(attribuer_id_bon(core.normaliser_ligne(ligne)))
                    M.recalculer()
                    sauver_session()
                JOB["traite"] += 1
                JOB["fichier"] = ligne.get("Fichier", "")
                JOB["message"] = f"Image {JOB['traite']}/{total} traitée : {JOB['fichier']}"
    except Exception as e:
        JOB["erreur"] = str(e)
    finally:
        JOB.update(actif=False, en_cours=0)
        JOB["message"] = "Terminé" if not JOB["erreur"] else "Erreur"


# ----------------------------------------------------------------------
# Authentification par mot de passe
# ----------------------------------------------------------------------
DUREE_SESSION = 12 * 3600
ROUTES_PUBLIQUES = {"/api/auth/status", "/api/auth/creer", "/api/auth/connexion"}


def hacher(mdp, sel=None):
    sel = sel or secrets.token_bytes(16)
    h = hashlib.pbkdf2_hmac("sha256", mdp.encode("utf-8"), sel, 200_000)
    return sel.hex() + ":" + h.hex()


def verifier(mdp, stocke):
    if not stocke or ":" not in stocke:
        return False
    sel_hex, h_hex = stocke.split(":", 1)
    h = hashlib.pbkdf2_hmac("sha256", mdp.encode("utf-8"), bytes.fromhex(sel_hex), 200_000)
    return hmac.compare_digest(h.hex(), h_hex)


def session_valide(request):
    jeton = request.cookies.get("sid", "")
    echeance = SESSIONS.get(jeton)
    if echeance and echeance > time.time():
        return True
    SESSIONS.pop(jeton, None)
    return False


def ouvrir_session(response):
    jeton = secrets.token_urlsafe(32)
    SESSIONS[jeton] = time.time() + DUREE_SESSION
    response.set_cookie("sid", jeton, httponly=True, samesite="strict", max_age=DUREE_SESSION)


@app.middleware("http")
async def garde_acces(request: Request, call_next):
    chemin = request.url.path
    if chemin.startswith("/api/") and chemin not in ROUTES_PUBLIQUES and not session_valide(request):
        return JSONResponse({"detail": "Connexion requise"}, status_code=401)
    return await call_next(request)


@app.get("/api/auth/status")
def auth_status(request: Request):
    return {"configure": bool(CONFIG["mdp"]), "connecte": session_valide(request)}


@app.post("/api/auth/creer")
def auth_creer(body: dict, response: Response):
    if CONFIG["mdp"]:
        raise HTTPException(409, "Un mot de passe existe déjà.")
    mdp = str(body.get("mdp", ""))
    if len(mdp) < 8:
        raise HTTPException(400, "Le mot de passe doit contenir au moins 8 caractères.")
    CONFIG["mdp"] = hacher(mdp)
    sauver_config()
    ouvrir_session(response)
    return {"ok": True}


@app.post("/api/auth/connexion")
def auth_connexion(body: dict, response: Response):
    maintenant = time.time()
    if maintenant < ECHECS["bloque"]:
        raise HTTPException(429, f"Trop de tentatives. Réessayez dans {int(ECHECS['bloque'] - maintenant)} s.")
    if not CONFIG["mdp"]:
        raise HTTPException(409, "Aucun mot de passe défini : créez-le d'abord.")
    if not verifier(str(body.get("mdp", "")), CONFIG["mdp"]):
        ECHECS["n"] += 1
        if ECHECS["n"] >= 5:
            ECHECS.update(n=0, bloque=maintenant + 60)
        raise HTTPException(401, "Mot de passe incorrect.")
    ECHECS.update(n=0, bloque=0.0)
    ouvrir_session(response)
    return {"ok": True}


@app.post("/api/auth/deconnexion")
def auth_deconnexion(request: Request, response: Response):
    SESSIONS.pop(request.cookies.get("sid", ""), None)
    response.delete_cookie("sid")
    return {"ok": True}


@app.put("/api/auth/mdp")
def auth_changer(body: dict):
    if not verifier(str(body.get("actuel", "")), CONFIG["mdp"]):
        raise HTTPException(401, "Mot de passe actuel incorrect.")
    nouveau = str(body.get("nouveau", ""))
    if len(nouveau) < 8:
        raise HTTPException(400, "Le nouveau mot de passe doit contenir au moins 8 caractères.")
    CONFIG["mdp"] = hacher(nouveau)
    sauver_config()
    SESSIONS.clear()  # toutes les sessions sont fermées : reconnexion nécessaire
    return {"ok": True}


# ----------------------------------------------------------------------
# Routes : interface
# ----------------------------------------------------------------------
@app.get("/", response_class=HTMLResponse)
def accueil():
    """Maquette fonctionnelle (tableau de bord en verre), branchée sur l'API."""
    with open(os.path.join(HERE, "static", "verre.html"), encoding="utf-8") as f:
        return HTMLResponse(f.read(), headers={"Cache-Control": "no-store"})


@app.get("/verre", response_class=HTMLResponse)
def accueil_verre():
    return accueil()


@app.get("/classique", response_class=HTMLResponse)
def accueil_classique():
    """Ancienne interface (grille tarifaire, paramètres de facturation)."""
    with open(os.path.join(HERE, "static", "index.html"), encoding="utf-8") as f:
        return HTMLResponse(f.read(), headers={"Cache-Control": "no-store"})


@app.get("/api/etat")
def api_etat():
    with VERROU:
        return JSONResponse(json.loads(json.dumps(etat(), default=str)))


class ParamsIn(BaseModel):
    pompe_active: bool = True
    forfait: float = 20000.0
    seuil: float = 40.0
    prix_sup: float = 500.0
    tva_pct: float = 19.0
    tolerance: float = 5.0


@app.put("/api/parametres")
def api_parametres(p: ParamsIn):
    with VERROU:
        M.params = {
            "pompe_active": p.pompe_active,
            "forfait": p.forfait or 20000.0,
            "seuil": p.seuil or 40.0,
            "prix_sup": p.prix_sup or 500.0,
            "tva_pct": p.tva_pct,
            "tolerance": max(0.0, p.tolerance),
        }
        M.recalculer()
        sauver_session()
    return {"ok": True}


@app.put("/api/grille")
def api_grille(body: dict):
    with VERROU:
        M.grille_tarifs = core.normaliser_grille(body)
        M.recalculer()
        sauver_session()
    return {"ok": True}


# ----------------------------------------------------------------------
# Routes : clés API Gemini
# ----------------------------------------------------------------------
@app.post("/api/cles")
def api_ajouter_cle(body: dict):
    cle = str(body.get("cle", "")).strip()
    if len(cle) < 20:
        raise HTTPException(400, "Cette clé semble incomplète.")
    if cle in CONFIG["api_keys"]:
        raise HTTPException(409, "Cette clé est déjà enregistrée.")
    CONFIG["api_keys"].append(cle)
    sauver_config()
    return {"ok": True, "nb_cles": len(CONFIG["api_keys"])}


@app.delete("/api/cles/{index}")
def api_supprimer_cle(index: int):
    if not 0 <= index < len(CONFIG["api_keys"]):
        raise HTTPException(404, "Clé introuvable.")
    del CONFIG["api_keys"][index]
    sauver_config()
    return {"ok": True, "nb_cles": len(CONFIG["api_keys"])}


# ----------------------------------------------------------------------
# Routes : bons
# ----------------------------------------------------------------------
@app.post("/api/import")
async def api_import(fichiers: list[UploadFile] = File(...)):
    if JOB["actif"]:
        raise HTTPException(409, "Une extraction est déjà en cours.")
    cles = list(CONFIG["api_keys"])
    if not cles:
        raise HTTPException(400, "Ajoutez d'abord au moins une clé API Gemini dans Paramètres.")
    lot = os.path.join(UPLOADS, datetime.datetime.now().strftime("%Y%m%d_%H%M%S_") + uuid.uuid4().hex[:6])
    os.makedirs(lot, exist_ok=True)
    deja = {r.get("Fichier") for r in M.resultats if r.get("N° Bon (Camion N°)") != "ERREUR"}
    chemins = []
    for f in fichiers:
        nom = os.path.basename(f.filename or "")
        if not nom.lower().endswith(EXTS_IMAGES) or nom in deja:
            continue
        chemin = os.path.join(lot, nom)
        with open(chemin, "wb") as out:
            out.write(await f.read())
        chemins.append(chemin)
    if not chemins:
        raise HTTPException(400, "Aucune nouvelle image valide (formats acceptés : jpg, png, webp, bmp, tif).")
    JOB.update(actif=True, arret=False, total=len(chemins), traite=0, en_cours=0, fichier="",
               debut=time.time(), durees=[], nb_cles=len(cles), message="Démarrage…", erreur=None)
    threading.Thread(target=tache_extraction, args=(chemins, cles), daemon=True).start()
    return {"ok": True, "fichiers": len(chemins), "nb_cles": len(cles),
            "estimation_sec": estimer(len(chemins), len(cles))}


@app.get("/api/job")
def api_job():
    return infos_job()


@app.post("/api/job/arret")
def api_job_arret():
    JOB["arret"] = True
    return {"ok": True}


@app.put("/api/bons/{bid}")
def api_modifier_bon(bid: str, body: dict):
    with VERROU:
        ligne = next((r for r in M.resultats if r.get("_id") == bid), None)
        if ligne is None:
            raise HTTPException(404, "Bon introuvable")
        for cle, val in body.items():
            if cle not in CHAMPS_BON:
                continue
            if cle in ("Qté Demandée (m³)", "Qté Livrée Cumulée (m³)"):
                ligne[cle] = M.parse_float(val)
            elif cle in ("N° Bon (Camion N°)", "Dosage (kg/m³)"):
                s = str(val).strip()
                ligne[cle] = int(s) if s.isdigit() else s
            elif cle == "Fournisseur":
                ligne[cle] = str(val).strip() or core.FOURNISSEUR_DEFAUT
            else:
                ligne[cle] = str(val).strip()
        M.recalculer()
        sauver_session()
    return {"ok": True}


# ----------------------------------------------------------------------
# Routes : grille, paiements
# ----------------------------------------------------------------------
@app.post("/api/paiements")
def api_ajouter_paiement(body: dict):
    with VERROU:
        pa = attribuer_id_paiement(valider_paiement(body))
        M.paiements.append(pa)
        sauver_session()
    return {"ok": True, "_id": pa["_id"]}


@app.put("/api/paiements/{pid}")
def api_modifier_paiement(pid: str, body: dict):
    with VERROU:
        idx = next((i for i, p in enumerate(M.paiements) if p.get("_id") == pid), None)
        if idx is None:
            raise HTTPException(404, "Paiement introuvable")
        pa = valider_paiement(body)
        pa["_id"] = pid
        M.paiements[idx] = pa
        sauver_session()
    return {"ok": True}


@app.delete("/api/paiements/{pid}")
def api_supprimer_paiement(pid: str):
    with VERROU:
        M.paiements = [p for p in M.paiements if p.get("_id") != pid]
        sauver_session()
    return {"ok": True}


# ----------------------------------------------------------------------
# Routes : export & session
# ----------------------------------------------------------------------
@app.get("/api/export")
def api_export(mode: str = "standard", client: str = "", projet: str = "",
               fournisseur: str = "", date: str = "", ecarts: bool = False):
    with VERROU:
        donnees = filtrer(client or None, projet or None, fournisseur or None, date or None, ecarts)
        if not donnees:
            raise HTTPException(400, "Aucune donnée à exporter avec ces filtres.")
        p = M.lire_parametres()
        styles = M.styles_export()
        horodatage = datetime.datetime.now().strftime("%Y%m%d_%H%M%S")
        prefixe = "MultiOnglets_Chantiers" if mode == "multi" else "Decompte"
        nom_fichier = f"{prefixe}_{horodatage}.xlsx"
        chemin = os.path.join(EXPORTS, nom_fichier)
        libelle = f"{client or 'Tous les clients'} | {projet or 'Tous les projets'} | {fournisseur or 'Tous les fournisseurs'}"
        with pd.ExcelWriter(chemin, engine="openpyxl") as writer:
            writer.book.calculation.fullCalcOnLoad = True
            writer.book.calculation.forceFullCalc = True
            writer.book.calculation.calcMode = "auto"
            writer.book.properties.title = f"{NOM_APPLICATION} {core.VERSION}"
            writer.book.properties.creator = "Diraf Architecture"
            writer.book.properties.subject = "Bons de livraison et consommation de béton"
            onglets = set()
            nom_det_g = M.nettoyer_nom_onglet("Detail_Global", onglets)
            nom_rec_g = M.nettoyer_nom_onglet("Synthese_Globale", onglets)
            nom_conso = M.nettoyer_nom_onglet("Consommation_Beton", onglets)
            nom_mens = M.nettoyer_nom_onglet("Recap_Mensuel", onglets)
            nom_pai = M.nettoyer_nom_onglet("Paiements", onglets)
            nom_alt = M.nettoyer_nom_onglet("Alertes_Ecarts", onglets)

            # 1. Détail, synthèse et consommation (comme la version bureau)
            df_det, df_rec = M.construire_dataframes_lot(donnees, p)
            last = M.ecrire_feuille_detail(writer, nom_det_g, df_det, styles)
            M.ecrire_feuille_recap(writer, nom_rec_g, nom_det_g, last, df_rec, p, libelle, styles)
            M.ecrire_feuille_consommation(writer, nom_conso, donnees, p, styles)
            # 2. Onglets transverses (session complète)
            M.ecrire_feuille_mensuelle(writer, nom_mens, nom_pai, p, styles)
            M.ecrire_feuille_paiements(writer, nom_pai, styles)
            M.ecrire_feuille_alertes(writer, nom_alt, p, styles)
            # 3. Multi-onglets : un détail et un récap par projet
            if mode == "multi":
                groupes = {}
                for r in donnees:
                    proj = str(r.get("Projet") or "").strip() or "Sans_Projet"
                    groupes.setdefault(proj, []).append(r)
                for proj_nom, lot in sorted(groupes.items()):
                    d_p, r_p = M.construire_dataframes_lot(lot, p)
                    n_det = M.nettoyer_nom_onglet(f"Det_{proj_nom}", onglets)
                    n_rec = M.nettoyer_nom_onglet(f"Recap_{proj_nom}", onglets)
                    last_p = M.ecrire_feuille_detail(writer, n_det, d_p, styles)
                    M.ecrire_feuille_recap(writer, n_rec, n_det, last_p, r_p, p, f"Projet : {proj_nom}", styles)
    return FileResponse(
        chemin,
        filename=nom_fichier,
        media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    )


@app.get("/api/session")
def api_session_telecharger():
    contenu = json.dumps(payload_session(), ensure_ascii=False, indent=2)
    return Response(
        contenu,
        media_type="application/json",
        headers={"Content-Disposition": 'attachment; filename="Session_Bons_Beton.json"'},
    )


@app.post("/api/session")
async def api_session_charger(fichier: UploadFile = File(...)):
    try:
        payload = json.loads((await fichier.read()).decode("utf-8"))
        with VERROU:
            appliquer_session(payload)
            sauver_session()
    except HTTPException:
        raise
    except Exception as e:
        raise HTTPException(400, f"Fichier de session invalide : {e}")
    return {"ok": True, "bons": len(M.resultats)}


@app.delete("/api/session")
def api_session_vider():
    with VERROU:
        M.resultats = []
        M.paiements = []
        sauver_session()
    return {"ok": True}


app.mount("/static", StaticFiles(directory=os.path.join(HERE, "static")), name="static")
