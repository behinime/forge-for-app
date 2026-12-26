import torch,sys,os
sys.path.insert(0,'/tmp/th'); from prompts import T
from diffusers import AutoPipelineForText2Image
torch.set_num_threads(4)
p=AutoPipelineForText2Image.from_pretrained("stabilityai/sdxl-turbo",torch_dtype=torch.bfloat16,low_cpu_mem_usage=True,variant="fp16")
K=[("bg",512,896,3),("hero",768,384,3),("mat",512,768,3),("panel",768,384,2),("btn",768,256,2),("btn2",768,256,2),("medal",384,384,3),("crest",384,384,3)]
ids=sys.argv[1:] or list(T)
for tid in ids:
    os.makedirs(f'/tmp/th/out/{tid}',exist_ok=True)
    look=T[tid][0]
    for i,(k,w,h,st) in enumerate(K):
        f=f'/tmp/th/out/{tid}/{k}.jpg'
        if os.path.exists(f): continue
        pr=T[tid][i+1]+(", "+look if k in('bg','hero','mat') else ", high detail texture")
        p(prompt=pr,num_inference_steps=st,guidance_scale=0.0,width=w,height=h).images[0].save(f,quality=90)
    print(tid,flush=True)
