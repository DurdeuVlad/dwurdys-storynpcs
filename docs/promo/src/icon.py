import sys; sys.path[:0]=['/tmp/promo/lib','/tmp/promo/storynpcs']
from render import page, render_all
B=dict(bg="#14111c",fg="#fff",accent="#b48cff",muted="#aaa")
css="""body{background:transparent}
.sq{position:absolute;inset:0;border-radius:96px;background:linear-gradient(150deg,#3b2a63 0%,#1c1430 70%);box-shadow:inset 0 0 0 10px rgba(180,140,255,.35)}
.bub{position:absolute;left:88px;top:110px;width:336px;height:250px;background:#f3eefc;border-radius:40px}
.tail{position:absolute;left:140px;top:340px;width:0;height:0;border-left:0 solid transparent;border-right:84px solid transparent;border-top:90px solid #f3eefc}
.ex{position:absolute;left:0;right:0;top:140px;text-align:center;font-family:'Space Grotesk';font-weight:700;font-size:200px;line-height:1;color:#f2c230;-webkit-text-stroke:6px #3b2a63}
.dots{position:absolute;left:150px;top:392px;display:flex;gap:26px}.dots i{width:44px;height:44px;border-radius:50%;background:#b48cff;display:block}"""
body='<div class="sq"></div><div class="bub"></div><div class="tail"></div><div class="ex">!</div>'
render_all([(page(B,body,512,512,css),512,512,'/tmp/promo/storynpcs/icon.png')])
