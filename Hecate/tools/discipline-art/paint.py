"""Paints the pictures of the discipline window from the renders of scenes.py and plates.py, with the brush of the Erethon menus.

Usage: python paint.py <folder with the renders> [discipline ...]
The places behind the skills are the ones of the group board in Aergia. Needs Pillow and numpy. Every result is seeded.
"""
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
SOURCES = HERE.parents[3]
sys.path.insert(0, str(SOURCES / 'Rhea' / 'theme'))
from brush import *  # noqa: E402
from PIL import ImageChops, ImageFilter  # noqa: E402

SIZE = (888, 480)
# The place, and the color it is seen in.
PLACES = {
    'vanguard': ('buried_halls', (.95, .58, .34)), 'swordstorm': ('other', (.42, .68, .82)), 'bladeweaver': ('gilded_temple', (.95, .5, .22)),
    'guardian': ('dungeon', (.25, .68, .85)), 'inquisitor': ('rotterswall_crypt', (.95, .3, .36)), 'hierophant': ('gilded_temple', (.98, .74, .3)),
    'cutthroat': ('arena', (.9, .24, .3)), 'sharpshooter': ('dungeon', (.32, .62, .95)), 'shadow': ('twice_born', (.58, .46, .98)),
}


def paint(name, folder):
    place, color = PLACES[name]
    behind = Image.open(SOURCES / 'Aergia/tools/board/pictures' / f'{place}.png').convert('RGB')
    width, height = behind.size
    tall = int(width * SIZE[1] / SIZE[0])
    top = (height - tall) // 2
    behind = behind.crop((0, top, width, top + tall)).resize(SIZE, Image.LANCZOS).filter(ImageFilter.GaussianBlur(3))
    light = np.asarray(behind.convert('L'), np.float32)[..., None] / 255
    data = np.asarray(behind, np.float32) / 255
    data = (light * np.array(color, np.float32) * .85 + data * .15) * .62 + np.array(color, np.float32) * .035
    behind = Image.fromarray((np.clip(data, 0, 1) * 255).astype(np.uint8))
    skill = Image.open(Path(folder) / f'{name}.png').convert('RGBA').resize(SIZE, Image.LANCZOS)
    picture = behind.copy()
    light = Path(folder) / f'{name}_light.png'
    plate = Image.open(light).convert('RGB').resize(SIZE, Image.LANCZOS) if light.exists() else Image.new('RGB', SIZE)
    picture = ImageChops.screen(picture, plate)
    picture.paste(skill, (0, 0), skill)
    # The light of the skill falls on everything around it
    glow = plate.point(lambda value: value // 2)
    glow.paste(skill, (0, 0), skill)
    for radius, share in ((10, .45), (46, .55)):
        picture = ImageChops.screen(picture, glow.filter(ImageFilter.GaussianBlur(radius)).point(lambda value, share=share: int(value * share)))
    canvas = Canvas(*SIZE, seed=80 + list(PLACES).index(name))
    canvas.paint(picture, np.ones((SIZE[1], SIZE[0]), np.float32), [(40, 110, .5, 0), (16, 50, .5, .08), (8, 24, .55, .06), (3, 11, .65, .06)])
    painted = np.asarray(canvas.image().convert('RGB'), np.float32)
    # Some of the drawing below shows through, which keeps edges readable at the size of a card
    mixed = painted * .5 + np.asarray(picture, np.float32) * .5
    Image.fromarray(mixed.astype(np.uint8)).save(HERE.parents[1] / 'src/main/rhea/assets' / f'discipline-{name}.webp', quality=90)
    print(name)


if __name__ == '__main__':
    for name in sys.argv[2:] or PLACES:
        paint(name, sys.argv[1])
