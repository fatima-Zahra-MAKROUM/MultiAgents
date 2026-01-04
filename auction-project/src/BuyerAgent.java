import jade.core.Agent;
import jade.core.AID;
import jade.core.behaviours.*;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import javax.swing.*;
import java.awt.*;

public class BuyerAgent extends Agent {
    private BuyerGUI gui;
    private double maxBudget;
    
    protected void setup() {
        Object[] args = getArguments();
        if (args != null && args.length > 0) {
            maxBudget = Double.parseDouble(args[0].toString());
        } else {
            maxBudget = 1000.0;
        }
        
        System.out.println("Agent Acheteur " + getAID().getLocalName() + 
                         " est prêt (Budget: " + maxBudget + " DH)");
        
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());
        ServiceDescription sd = new ServiceDescription();
        sd.setType("buyer");
        sd.setName("buyer-service");
        dfd.addServices(sd);
        
        try {
            DFService.register(this, dfd);
        } catch (FIPAException fe) {
            fe.printStackTrace();
        }
        
        gui = new BuyerGUI(this);
        gui.setVisible(true);
        
        addBehaviour(new ReceiveCFPBehaviour());
        
        addBehaviour(new ReceiveResultBehaviour());
    }
    
    public void setMaxBudget(double budget) {
        this.maxBudget = budget;
        gui.displayMessage("Budget maximum mis à jour: " + budget + " DH");
    }
    
    private class ReceiveCFPBehaviour extends CyclicBehaviour {
        public void action() {
            MessageTemplate mt = MessageTemplate.MatchConversationId("auction-cfp");
            ACLMessage msg = receive(mt);
            
            if (msg != null) {
                String content = msg.getContent();
                String[] parts = content.split(";");
                String article = parts[0];
                double minPrice = Double.parseDouble(parts[1]);
                
                gui.displayMessage("\n--- Nouvel Appel d'Offres ---");
                gui.displayMessage("Article: " + article);
                gui.displayMessage("Prix minimum: " + minPrice + " DH");
                
                if (parts.length > 2) {
                    double currentBest = Double.parseDouble(parts[2]);
                    int round = Integer.parseInt(parts[3]);
                    gui.displayMessage("Tour " + round + " - Meilleure offre: " + currentBest + " DH");
                }
                
                ACLMessage reply = msg.createReply();
                
                if (minPrice > maxBudget) {
                    reply.setPerformative(ACLMessage.REFUSE);
                    reply.setContent("Budget insuffisant");
                    gui.displayMessage("[X] Refus de participer (budget insuffisant)");
                } else {
                    double proposedPrice = calculateRandomProposal(minPrice);
                    
                    if (proposedPrice <= maxBudget) {
                        reply.setPerformative(ACLMessage.PROPOSE);
                        reply.setContent(String.valueOf(proposedPrice));
                        gui.displayMessage("[OK] Proposition envoyée: " + proposedPrice + " DH");
                    } else {
                        reply.setPerformative(ACLMessage.REFUSE);
                        reply.setContent("Prix trop élevé");
                        gui.displayMessage("[X] Refus de participer (prix trop élevé)");
                    }
                }
                
                reply.setConversationId("auction-proposal");
                send(reply);
            } else {
                block();
            }
        }
    }
    
    private double calculateRandomProposal(double minPrice) {
        double range = maxBudget - minPrice;
        double randomPrice = minPrice + (Math.random() * range);
        return Math.round(randomPrice * 100.0) / 100.0;
    }
    
    private class ReceiveResultBehaviour extends CyclicBehaviour {
        public void action() {
            MessageTemplate mt = MessageTemplate.MatchConversationId("auction-result");
            ACLMessage msg = receive(mt);
            
            if (msg != null) {
                gui.displayMessage("\n=== RÉSULTAT ===");
                if (msg.getPerformative() == ACLMessage.ACCEPT_PROPOSAL) {
                    gui.displayMessage("*** GAGNE *** " + msg.getContent());
                    gui.setWinner(true);
                } else {
                    gui.displayMessage("[X] " + msg.getContent());
                    gui.setWinner(false);
                }
            } else {
                block();
            }
        }
    }
    
    protected void takeDown() {
        try {
            DFService.deregister(this);
        } catch (FIPAException fe) {
            fe.printStackTrace();
        }
        
        if (gui != null) {
            gui.dispose();
        }
        System.out.println("Agent Acheteur " + getAID().getLocalName() + " se termine.");
    }
}

class BuyerGUI extends JFrame {
    private BuyerAgent agent;
    private JTextArea messageArea;
    private JTextField budgetField;
    private JPanel statusPanel;
    
    public BuyerGUI(BuyerAgent a) {
        super("Agent Acheteur - " + a.getLocalName());
        agent = a;
        
        setLayout(new BorderLayout());
        
        JPanel configPanel = new JPanel(new GridLayout(2, 2, 5, 5));
        configPanel.setBorder(BorderFactory.createTitledBorder("Configuration"));
        
        configPanel.add(new JLabel("Budget maximum (DH):"));
        budgetField = new JTextField("1000");
        configPanel.add(budgetField);
        
        JButton applyButton = new JButton("Appliquer");
        applyButton.addActionListener(e -> {
            try {
                double budget = Double.parseDouble(budgetField.getText());
                agent.setMaxBudget(budget);
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "Budget invalide!");
            }
        });
        configPanel.add(applyButton);
        
        add(configPanel, BorderLayout.NORTH);
        
        messageArea = new JTextArea(15, 40);
        messageArea.setEditable(false);
        messageArea.setFont(new Font("Monospaced", Font.PLAIN, 11));
        JScrollPane scrollPane = new JScrollPane(messageArea);
        scrollPane.setBorder(BorderFactory.createTitledBorder("Activités"));
        add(scrollPane, BorderLayout.CENTER);
        
        statusPanel = new JPanel();
        statusPanel.setBorder(BorderFactory.createEtchedBorder());
        statusPanel.add(new JLabel("En attente..."));
        add(statusPanel, BorderLayout.SOUTH);
        
        setSize(500, 450);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    }
    
    public void displayMessage(String message) {
        messageArea.append(message + "\n");
        messageArea.setCaretPosition(messageArea.getDocument().getLength());
    }
    
    public void setWinner(boolean won) {
        statusPanel.removeAll();
        if (won) {
            JLabel label = new JLabel("*** GAGNANT! ***");
            label.setForeground(Color.GREEN);
            label.setFont(new Font("Arial", Font.BOLD, 14));
            statusPanel.add(label);
        } else {
            JLabel label = new JLabel("Enchère perdue");
            label.setForeground(Color.RED);
            statusPanel.add(label);
        }
        statusPanel.revalidate();
        statusPanel.repaint();
    }
}