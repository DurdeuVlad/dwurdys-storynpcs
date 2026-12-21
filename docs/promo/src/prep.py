from PIL import Image
import os
R='/tmp/storynpcs-cap/raw/'; O='/tmp/promo/storynpcs/shots/'; os.makedirs(O,exist_ok=True)
AR=1920/890
def crop(name,x0,y0,x1,out=None):
    im=Image.open(R+name).convert('RGB'); h=round((x1-x0)/AR)
    c=im.crop((x0,y0,x1,y0+h)).resize((1920,890),Image.LANCZOS)
    c.save(O+(out or name)); return c
def pair(a,b,out,ba=(320,50,1600),bb=(320,50,1600)):
    # two panels side by side, each 952x890 with an 16 px gap
    W=952; ar=W/890
    canvas=Image.new('RGB',(1920,890),(20,17,28))
    for i,(n,(x0,y0,x1)) in enumerate([(a,ba),(b,bb)]):
        im=Image.open(R+n).convert('RGB'); h=round((x1-x0)/ar)
        canvas.paste(im.crop((x0,y0,x1,y0+h)).resize((W,890),Image.LANCZOS),(i*(W+16),0))
    canvas.save(O+out)
crop('sn_06_quest_editor.png',320,50,1600)
crop('sn_11_npc_editor.png',320,50,1600)
crop('sn_13b_rules_form.png',320,50,1600)
crop('sn_14_hub.png',320,50,1600)
crop('sn_15c_mail_read.png',320,470,1600)
pair('sn_07_factions.png','sn_08_faction_editor.png','factions_pair.png',(330,60,1000),(330,60,1330))
def band(name,y0,out=None):
    im=Image.open(R+name).convert('RGB'); im.crop((0,y0,1920,y0+890)).save(O+(out or name))
for n in ['sn_02_dialogue.png','sn_03_dialogue_choice.png','sn_21_dialogue_preview_fixed.png']: band(n,45)
band('sn_17b_reload_fixed.png',190)
band('sn_04_graph_editor.png',0)
crop('sn_09_trade.png',320,50,1600)
crop('sn_10_bank.png',320,50,1600)
