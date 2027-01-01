import pathlib, sys, unittest
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]))
from prepare import catalog

class CatalogTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls): cls.d=catalog()
    def test_bright_star_positions_and_unique_ids(self):
        stars={s[0]:s for s in self.d['stars']}
        self.assertEqual(len(stars),len(self.d['stars']))
        self.assertGreater(len(stars),9000)
        sirius=stars[2491]
        self.assertEqual(sirius[1],'Sirius')
        self.assertAlmostEqual(sirius[3],101.287,delta=.002)
        self.assertAlmostEqual(sirius[4],-16.716,delta=.002)
        self.assertAlmostEqual(sirius[5],-1.46,delta=.02)
        self.assertGreater(stars[424][4],89)
    def test_figures_and_local_images(self):
        ids={s[0] for s in self.d['stars']}
        self.assertGreaterEqual(len(self.d['figures']),88)
        for _,_,segs in self.d['figures']:
            for seg in segs:self.assertTrue(set(seg)<=ids)
        self.assertIn('M31',self.d['facts'])
        self.assertTrue(self.d['images']['M31'][3])
    def test_signed_catalogue_coordinates(self):
        m31=next(d for d in self.d['deep'] if d[0]=='M31')
        self.assertAlmostEqual(m31[4],10.685,delta=.02)
        self.assertAlmostEqual(m31[5],41.269,delta=.02)
        self.assertTrue(any(d[5]<-70 for d in self.d['deep']))
if __name__=='__main__': unittest.main()
