"""Check the inputs needed for a clean ROM import in a packaged Android APK."""
from pathlib import Path
import sys
from zipfile import ZipFile

root = Path(__file__).resolve().parents[2]
with ZipFile(sys.argv[1]) as apk:
    recipes = [root / "config.yml"]
    for folder in ("yamls", "meta"):
        recipes.extend(path for path in (root / folder).rglob("*") if path.is_file())
    for recipe in recipes:
        name = "assets/" + recipe.relative_to(root).as_posix()
        if apk.read(name) != recipe.read_bytes():
            raise ValueError(f"Packaged recipe differs: {name}")
    if not apk.getinfo("assets/spaghetti.o2r").file_size:
        raise ValueError("Empty engine archive")
print(f"Verified {len(recipes)} ROM extraction inputs and the engine archive")
