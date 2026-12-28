PIECES = {'P':10,'N':30,'B':30,'R':50,'Q':90,'K':0,'p':-10,'n':-30,'b':-30,'r':-50,'q':-90,'k':0}
def eval_fen(fen: str) -> int:
    return sum(PIECES.get(ch, 0) for ch in fen.split(' ')[0])
if __name__ == '__main__':
    import sys
    print(eval_fen(sys.argv[1] if len(sys.argv)>1 else 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w - - 0 1'))
