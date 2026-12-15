import socket,sys,time,base64,json,hmac,hashlib
from cryptography.hazmat.primitives.serialization import load_der_public_key
from cryptography.hazmat.primitives.asymmetric import padding
mode,user,site=sys.argv[1],sys.argv[2],sys.argv[3]
s=socket.create_connection(("127.0.0.1",8192),5); g=s.recv(256).decode().split(); print("greeting",g)
if mode=="v1":
    key=load_der_public_key(base64.b64decode(open("/home/user/vt/plugins/Votifier/rsa/public.key").read()))
    msg=f"VOTE\n{site}\n{user}\n127.0.0.1\n{int(time.time())}\n".encode()
    s.sendall(key.encrypt(msg,padding.PKCS1v15()))
else:
    import re
    tok=re.search(r"default:\s*(\S+)",open("/home/user/vt/plugins/Votifier/config.yml").read()).group(1)
    p=json.dumps({"serviceName":site,"username":user,"address":"127.0.0.1","timestamp":int(time.time()*1000),"challenge":g[2]})
    sig=base64.b64encode(hmac.new(tok.encode(),p.encode(),hashlib.sha256).digest()).decode()
    body=json.dumps({"payload":p,"signature":sig}).encode()
    s.sendall((0x733a).to_bytes(2,'big')+len(body).to_bytes(2,'big')+body); time.sleep(.5); print(s.recv(512))
s.close()
