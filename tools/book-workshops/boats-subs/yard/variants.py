"""Colour and trim variations of the designs: only the arguments change, the machinery and the lines stay. python3 variants.py out.png"""
from fleet import *
from sheet import sheet
R = lambda c: f'tfmg:{c}_rebar_concrete'
V = [('launch', dict(hull='dark_oak_planks', bottom='dark_oak_planks', deckw='spruce', trim='bamboo', seat='red'), 'Launch in dark oak and bamboo'),
     ('cruiser', dict(hull='mangrove_planks', bottom='dark_oak_planks', trim='birch', wall='bamboo_planks', roof='mangrove', cloth='red'), 'Cabin cruiser in mangrove'),
     ('trawler', dict(hull='mangrove_planks', stripe='birch_planks', bottom='dark_oak_planks', trim='dark_oak', wall='bamboo_planks', roof='warped', funnel_style='copper'), 'Trawler in wood only (70 lighter)'),
     ('narrowboat', dict(hull=R('blue'), panel='birch_planks', trim='spruce', roof='spruce', cloth='blue', deckw='oak'), 'Narrowboat in blue and birch'),
     ('longship', dict(hull='oak_planks', strake='mangrove_planks', trim='mangrove', c1='black', c2='yellow', shields=('black', 'yellow')), 'Longship with a black and yellow sail'),
     ('sloop', dict(hull='mangrove_planks', stripe='birch_planks', bottom='dark_oak_planks', wood='birch', sail='red'), 'Sloop with red sails'),
     ('brigantine', dict(hull='spruce_planks', band='mangrove_planks', bottom='dark_oak_planks', sail='black', flag='black'), 'Brigantine under black sails'),
     ('steamer', dict(white='birch_planks', hull='warped_planks', bottom='dark_oak_planks', trim='warped', floor='oak'), 'Steamer in warped wood and birch'),
     ('explorer', dict(hull=R('red'), trim=R('white'), belly=R('white'), cloth='red'), 'Explorer in red and white'),
     ('nautilus', dict(hull='create:cut_deepslate', plate='create:small_deepslate_bricks', rib='waxed_cut_copper', brass='create:polished_cut_deepslate'), 'Nautilus in deepslate and copper'),
     ('uboat', dict(hull=R('blue'), bottom=R('black'), trim=R('black'), wood='spruce'), 'U-boat in navy blue'),
     ('whale', dict(skin=R('black'), belly=R('white'), fin=R('black'), cloth='white'), 'The whale as an orca')]
if __name__ == '__main__':
    import concurrent.futures as F
    def one(v):
        n, f, c = v; p = f'/tmp/var_{n}.png'; picture(f, p, water=FLEET[n][1], views=((40, 14),), W=640, H=440, spp=8); return p, c
    built = [(n, book(make(n, name=f'{n} variant', **k))[0], c) for n, k, c in V]
    with F.ThreadPoolExecutor(1) as x: r = list(x.map(one, built))
    sheet(sys.argv[1], r, 4, 480, 18)
