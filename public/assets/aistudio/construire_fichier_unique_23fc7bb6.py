"""Construit Gestion_de_Beton.py : toute l'application dans un seul fichier.

Usage (depuis ce dossier) : python3 construire_fichier_unique.py
"""
import base64
import os
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
SOURCES = ["app.py", "moteur.py", "gestion_de_beton_v12_4.py",
           "static/verre.html", "static/index.html", "static/logo.png"]
SORTIE = os.path.join(HERE, "Gestion_de_Beton.py")


def encoder(chemin):
    with open(os.path.join(HERE, chemin), "rb") as f:
        brut = f.read()
    b64 = base64.b64encode(zlib.compress(brut, 9)).decode("ascii")
    # découpé en lignes de 100 caractères pour rester lisible
    return "\n".join(b64[i:i + 100] for i in range(0, len(b64), 100))


ENTETE = '''#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Gestion de Béton — l'application complète dans ce seul fichier.

Lancement :
    python3 Gestion_de_Beton.py                  serveur local + ouverture du navigateur
    python3 Gestion_de_Beton.py --port 8080      autre port
    python3 Gestion_de_Beton.py --reseau         accessible depuis les autres postes du réseau
    python3 Gestion_de_Beton.py --sans-navigateur

Prérequis : Python 3.10+ avec tkinter, puis
    pip install fastapi uvicorn httpx python-multipart pandas openpyxl pillow google-genai

Les données (mot de passe, clés Gemini, bons, paiements, exports) sont dans le
dossier "data" à côté de ce fichier. Le code est extrait dans un dossier
temporaire à chaque lancement et supprimé à la fermeture.
"""
import argparse
import atexit
import base64
import os
import shutil
import socket
import sys
import tempfile
import threading
import webbrowser
import zlib

sys.dont_write_bytecode = True

# Code de l'application (encodé en base64 + zlib)
FICHIERS = {
'''

FIN = '''
}


def extraire_code():
    dossier = tempfile.mkdtemp(prefix="gestion_beton_")
    atexit.register(shutil.rmtree, dossier, True)
    for nom, contenu in FICHIERS.items():
        chemin = os.path.join(dossier, nom)
        os.makedirs(os.path.dirname(chemin), exist_ok=True)
        with open(chemin, "wb") as f:
            f.write(zlib.decompress(base64.b64decode("".join(contenu.split()))))
    return dossier


def dossier_donnees():
    base = os.path.dirname(os.path.abspath(__file__))
    for candidat in (os.path.join(base, "data"),
                     os.path.join(os.path.expanduser("~"), "GestionDeBeton", "data")):
        try:
            os.makedirs(candidat, exist_ok=True)
            with open(os.path.join(candidat, ".test_ecriture"), "w") as f:
                f.write("ok")
            os.remove(os.path.join(candidat, ".test_ecriture"))
            return candidat
        except OSError:
            continue
    raise SystemExit("Impossible d'écrire les données (ni à côté du fichier, ni dans le dossier personnel).")


def port_libre(souhaite):
    for port in range(souhaite, souhaite + 20):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
            try:
                s.bind(("127.0.0.1", port))
                return port
            except OSError:
                continue
    raise SystemExit(f"Aucun port libre entre {souhaite} et {souhaite + 19}.")


def main():
    parser = argparse.ArgumentParser(description="Gestion de Béton")
    parser.add_argument("--port", type=int, default=8000)
    parser.add_argument("--reseau", action="store_true", help="écouter sur le réseau local")
    parser.add_argument("--sans-navigateur", action="store_true")
    args = parser.parse_args()

    donnees = dossier_donnees()
    os.environ["EXTRACTEUR_DATA"] = donnees
    dossier = extraire_code()
    sys.path.insert(0, dossier)

    try:
        import uvicorn
        import app as application
    except ImportError as e:
        raise SystemExit(f"Module manquant : {e.name}\\n"
                         "Installez : pip install fastapi uvicorn httpx python-multipart pandas openpyxl pillow google-genai")

    import signal
    signal.signal(signal.SIGTERM, lambda signum, frame: sys.exit(0))  # nettoie le dossier temporaire

    port = port_libre(args.port)
    hote = "0.0.0.0" if args.reseau else "127.0.0.1"
    url = f"http://localhost:{port}/"
    print("Gestion de Béton démarrée.")
    print(f"  Adresse : {url}")
    print(f"  Données : {donnees}")
    print("  Pour arrêter : Ctrl+C")
    if not args.sans_navigateur:
        threading.Timer(1.5, lambda: webbrowser.open(url)).start()
    uvicorn.run(application.app, host=hote, port=port, log_level="warning")


if __name__ == "__main__":
    main()
'''

with open(SORTIE, "w", encoding="utf-8") as out:
    out.write(ENTETE)
    for nom in SOURCES:
        out.write(f'    "{nom}": """\n{encoder(nom)}\n""",\n')
    out.write(FIN)
os.chmod(SORTIE, 0o755)
print("écrit :", SORTIE, os.path.getsize(SORTIE), "octets")
